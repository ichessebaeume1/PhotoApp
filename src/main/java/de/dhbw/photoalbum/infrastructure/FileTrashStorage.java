package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.TrashEntry;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.TrashStorage;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.infrastructure.AlbumDocument.PhotoDocument;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Papierkorb im Dateisystem nach ADR-003 (Copy-before-delete).
 * Ablauf: Dateien nach {@code trash/<entryId>/files/} kopieren und byteweise prüfen, dann
 * {@code manifest.json} atomar schreiben (Commit), erst danach die Originale entfernen.
 * Ein Eintragsverzeichnis ohne Manifest ist ein nicht abgeschlossener Vorgang; es dient als
 * Journal und wird beim Wiederanlauf ({@link #recover()}) verworfen, die Originale sind dann vollständig.
 * Beim Entfernen eines Fotos wird zusätzlich vor dem Speichern des Albums
 * {@code trash-journal/<photoId>.json} geschrieben ({@link PhotoRemovalJournal}); so kann der
 * Wiederanlauf ein Foto, das schon aus dem gespeicherten Album entfernt, aber noch nicht im
 * Papierkorb ist, nachträglich in den Papierkorb legen.
 */
public final class FileTrashStorage implements TrashStorage {
    private static final System.Logger LOG = System.getLogger(FileTrashStorage.class.getName());
    private static final String MANIFEST = "manifest.json";
    private static final String FILES = "files";

    /** Dateioperationen; im Test austauschbar, um Fehler gezielt auszulösen (ADR-003). */
    interface FileOperations {
        default void copy(Path source, Path target) throws IOException {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }

        default void delete(Path file) throws IOException {
            Files.deleteIfExists(file);
        }
    }

    /** Ergebnis eines Wiederanlaufs, für Log und Tests. */
    public record RecoveryResult(int discardedIncompleteEntries, int resumedAlbumMoves, int removedLeftoverFiles,
                                 int completedPhotoRemovals) {}

    private final Path dataDirectory;
    private final Path trashDirectory;
    private final Path journalDirectory;
    private final FileAlbumRepository albums;
    private final Clock clock;
    private final Duration retention;
    private final FileOperations files;

    /**
     * @param retention Aufbewahrungsdauer im Papierkorb; fachlich 30 Tage (GR-07), vom Aufrufer vorgegeben
     */
    public FileTrashStorage(Path dataDirectory, FileAlbumRepository albums, Clock clock, Duration retention) {
        this(dataDirectory, albums, clock, retention, new FileOperations() { });
    }

    FileTrashStorage(Path dataDirectory, FileAlbumRepository albums, Clock clock, Duration retention,
                     FileOperations files) {
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "Datenverzeichnis fehlt").toAbsolutePath().normalize();
        this.trashDirectory = this.dataDirectory.resolve("trash");
        this.journalDirectory = this.dataDirectory.resolve("trash-journal");
        this.albums = Objects.requireNonNull(albums, "AlbumRepository fehlt");
        this.clock = Objects.requireNonNull(clock, "Clock fehlt");
        this.retention = Objects.requireNonNull(retention, "Aufbewahrungsdauer fehlt");
        this.files = Objects.requireNonNull(files, "Dateioperationen fehlen");
    }

    /** Verschiebt alle Fotos eines bereits als gelöscht gespeicherten Albums in den Papierkorb. */
    TrashResult moveAlbum(Album album) {
        if (album.deletedAt() == null) {
            throw new IllegalStateException("Album ist nicht als gelöscht gespeichert");
        }
        List<PhotoDocument> photos = album.photos().stream().map(PhotoDocument::from).toList();
        return move(manifest(album.id(), null, album.name(), album.deletedAt(), photos));
    }

    /** Schreibt das Journal für das Entfernen eines Fotos, bevor das Album gespeichert wird (ADR-003). */
    void recordPhotoRemoval(UUID albumId, Photo photo) {
        Objects.requireNonNull(albumId, "Album-ID fehlt");
        Objects.requireNonNull(photo, "Foto fehlt");
        PhotoRemovalJournal journal = new PhotoRemovalJournal(PhotoRemovalJournal.CURRENT_SCHEMA_VERSION, albumId,
                clock.instant().toString(), PhotoDocument.from(photo));
        try {
            DataFiles.writeAtomically(journalFile(albumId, photo.id()),
                    target -> JsonSupport.MAPPER.writeValue(target.toFile(), journal));
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Journal für Fotoentfernung nicht geschrieben: " + photo.id(), e);
            throw new StorageError("Das Entfernen konnte nicht vorbereitet werden. Das Foto bleibt im Album.", e);
        }
    }

    /**
     * Verschiebt ein bereits aus dem Album entferntes Foto in den Papierkorb. Nach dem Commit ist das
     * Journal erledigt. Scheitert das Verschieben, bleibt es für den Wiederanlauf bestehen.
     */
    TrashResult movePhoto(UUID albumId, Photo photo) {
        Objects.requireNonNull(photo, "Foto fehlt");
        TrashResult result = move(manifest(albumId, photo.id(), photo.title(), clock.instant(),
                List.of(PhotoDocument.from(photo))));
        DataFiles.deleteQuietly(journalFile(albumId, photo.id()));
        return result;
    }

    @Override
    public List<TrashEntry> findAll() {
        List<TrashEntry> entries = new ArrayList<>();
        for (TrashManifest manifest : committedManifests()) {
            entries.add(manifest.toEntry());
        }
        entries.sort(Comparator.comparing(TrashEntry::deletedAt).reversed().thenComparing(TrashEntry::id));
        return List.copyOf(entries);
    }

    @Override
    public Photo findPhoto(UUID entryId) {
        TrashManifest manifest = readManifest(entryId);
        if (manifest.photoId() == null) {
            throw new ValidationError("Der Papierkorbeintrag ist ein Album und kein einzelnes Foto.");
        }
        return albums.resolveSharedPhoto(manifest.photos().get(0).toPhoto());
    }

    /**
     * Kopiert die Dateien des Eintrags an ihre ursprünglichen Orte zurück und prüft sie byteweise.
     * Vorher wird geprüft, dass jede im Manifest referenzierte Kopie vorhanden und lesbar ist;
     * fehlt eine, wird nichts zurückkopiert. Der Eintrag bleibt vollständig erhalten, bis
     * {@link #purge(UUID)} aufgerufen wird.
     */
    @Override
    public void copyForRestore(UUID entryId) {
        TrashManifest manifest = readManifest(entryId);
        Path entryFiles = trashDirectory.resolve(entryId.toString()).resolve(FILES);
        List<String> references = privateReferences(manifest);
        for (PhotoDocument document : manifest.photos()) {
            Photo photo = document.toPhoto();
            if (albums.isSharedPhoto(photo.id())) {
                for (String reference : references(photo)) {
                    if (!Files.isReadable(DataFiles.resolveReference(dataDirectory, reference))) {
                        throw new StorageError("Eine gemeinsame Fotodatei konnte nicht gelesen werden.");
                    }
                }
            }
        }
        for (String reference : references) {
            Path copy = entryFiles.resolve(fileName(reference));
            if (!Files.isRegularFile(copy) || !Files.isReadable(copy)) {
                LOG.log(System.Logger.Level.ERROR, "Kopie im Papierkorb fehlt oder ist nicht lesbar: " + copy);
                throw new StorageError(
                        "Eine Datei im Papierkorb fehlt oder ist nicht lesbar. Es wurde nichts wiederhergestellt.");
            }
        }
        try {
            for (String reference : references) {
                Path copy = entryFiles.resolve(fileName(reference));
                Path target = DataFiles.resolveReference(dataDirectory, reference);
                if (Files.isRegularFile(target) && Files.mismatch(copy, target) == -1) {
                    continue;
                }
                DataFiles.writeAtomically(target, temporary -> files.copy(copy, temporary));
                verifyIdentical(copy, target);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Wiederherstellung fehlgeschlagen: " + entryId, e);
            throw new StorageError("Die Dateien konnten nicht wiederhergestellt werden. Der Papierkorb bleibt unverändert.", e);
        }
    }

    /**
     * Entfernt den Eintrag endgültig. Originale, die nach einer abgebrochenen Bereinigung noch
     * vorhanden und keinem aktiven Album zugeordnet sind, werden mit entfernt. Bei einem
     * Album-Eintrag wird zuerst die noch als gelöscht gespeicherte {@code album.json} entfernt,
     * damit der Wiederanlauf das Album nicht erneut in den Papierkorb legt. Bricht der Vorgang
     * danach ab, bleibt der Eintrag sichtbar und kann erneut endgültig gelöscht werden.
     */
    @Override
    public void purge(UUID entryId) {
        albums.withPhotoLock(() -> {
            purgeLocked(entryId);
            return null;
        });
    }

    private void purgeLocked(UUID entryId) {
        TrashManifest manifest = readManifest(entryId);
        if (manifest.photoId() == null) {
            albums.removeDeletedAlbum(manifest.albumId());
        }
        Set<String> protectedReferences = activeReferences();
        for (TrashManifest other : committedManifests()) {
            if (!other.entryId().equals(entryId)) {
                protectedReferences.addAll(references(other));
            }
        }
        removeUnreferencedOriginals(manifest, activeReferences());
        for (PhotoDocument document : manifest.photos()) {
            Photo photo = document.toPhoto();
            if (albums.isSharedPhoto(photo.id()) && !protectedReferences.contains(photo.storageRef())) {
                try {
                    for (String reference : references(photo)) {
                        files.delete(DataFiles.resolveReference(dataDirectory, reference));
                    }
                    albums.removeSharedPhoto(photo.id());
                } catch (IOException e) {
                    throw new StorageError("Das gemeinsame Foto konnte nicht endgültig gelöscht werden.", e);
                }
            }
        }
        DataFiles.deleteRecursively(trashDirectory.resolve(entryId.toString()));
    }

    /**
     * Wiederanlauf beim Start, vor Freigabe der Oberfläche (ADR-003): nicht abgeschlossene Einträge
     * verwerfen, journalisierte Fotoentfernungen abschließen oder verwerfen,
     * Papierkorb-Verschiebungen gelöschter Alben fortsetzen und Originale nach einem
     * Commit bereinigen. Originale aktiver Alben werden nie entfernt.
     */
    public RecoveryResult recover() {
        return albums.withPhotoLock(this::recoverLocked);
    }

    private RecoveryResult recoverLocked() {
        int discarded = discardIncompleteEntries();
        int completedRemovals = completePhotoRemovals();
        Set<UUID> albumsInTrash = new HashSet<>();
        for (TrashManifest manifest : committedManifests()) {
            if (manifest.photoId() == null) {
                albumsInTrash.add(manifest.albumId());
            }
        }
        int resumed = 0;
        for (UUID albumId : albums.allAlbumIds()) {
            if (albumsInTrash.contains(albumId)) {
                continue;
            }
            try {
                boolean moved = albums.withAlbumLock(albumId, () -> {
                    Album album = albums.findById(albumId);
                    if (album.deletedAt() == null) {
                        return false;
                    }
                    moveAlbum(album);
                    return true;
                });
                resumed += moved ? 1 : 0;
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Papierkorb für Album nicht fortgesetzt: " + albumId, e);
            }
        }
        Set<String> active = activeReferences();
        int removed = 0;
        for (TrashManifest manifest : committedManifests()) {
            removed += removeUnreferencedOriginals(manifest, active);
        }
        RecoveryResult result = new RecoveryResult(discarded, resumed, removed, completedRemovals);
        LOG.log(System.Logger.Level.INFO, "Wiederanlauf Papierkorb: " + result);
        return result;
    }

    private TrashManifest manifest(UUID albumId, UUID photoId, String title, Instant deletedAt,
                                   List<PhotoDocument> photos) {
        return new TrashManifest(TrashManifest.CURRENT_SCHEMA_VERSION, UUID.randomUUID(), albumId, photoId, title,
                deletedAt.toString(), deletedAt.plus(retention).toString(), photos);
    }

    private TrashResult move(TrashManifest manifest) {
        Path entryDirectory = trashDirectory.resolve(manifest.entryId().toString());
        List<Path> originals = new ArrayList<>();
        boolean committed = false;
        try {
            Files.createDirectories(entryDirectory.resolve(FILES));
            List<String> references = privateReferences(manifest);
            ensureFreeSpace(references);
            for (String reference : references) {
                Path original = DataFiles.resolveReference(dataDirectory, reference);
                if (!Files.isRegularFile(original)) {
                    LOG.log(System.Logger.Level.WARNING, "Datei fehlt und wird übersprungen: " + original);
                    continue;
                }
                Path copy = entryDirectory.resolve(FILES).resolve(fileName(reference));
                files.copy(original, copy);
                verifyIdentical(original, copy);
                originals.add(original);
            }
            DataFiles.writeAtomically(entryDirectory.resolve(MANIFEST),
                    target -> JsonSupport.MAPPER.writeValue(target.toFile(), manifest));
            committed = true;
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Papierkorb vor dem Commit abgebrochen: " + entryDirectory, e);
            throw new StorageError("Die Dateien konnten nicht in den Papierkorb verschoben werden. Es wurde nichts gelöscht.", e);
        } finally {
            if (!committed) {
                DataFiles.deleteRecursively(entryDirectory);
            }
        }
        boolean cleanupPending = false;
        for (Path original : originals) {
            try {
                files.delete(original);
            } catch (IOException e) {
                cleanupPending = true;
                LOG.log(System.Logger.Level.WARNING, "Original nach Commit nicht entfernt: " + original, e);
            }
        }
        return new TrashResult(cleanupPending);
    }

    private void ensureFreeSpace(List<String> references) throws IOException {
        long required = 0;
        for (String reference : references) {
            Path original = DataFiles.resolveReference(dataDirectory, reference);
            if (Files.isRegularFile(original)) {
                required += Files.size(original);
            }
        }
        if (required > Files.getFileStore(trashDirectory).getUsableSpace()) {
            throw new IOException("Nicht genug freier Speicher für den Papierkorb: " + required + " Bytes");
        }
    }

    private static void verifyIdentical(Path expected, Path actual) throws IOException {
        if (Files.mismatch(expected, actual) != -1) {
            throw new IOException("Kopie weicht vom Original ab: " + actual);
        }
    }

    private int removeUnreferencedOriginals(TrashManifest manifest, Set<String> activeReferences) {
        Path entryFiles = trashDirectory.resolve(manifest.entryId().toString()).resolve(FILES);
        int removed = 0;
        for (String reference : privateReferences(manifest)) {
            Path original = DataFiles.resolveReference(dataDirectory, reference);
            boolean safeToRemove = !activeReferences.contains(reference)
                    && Files.isRegularFile(entryFiles.resolve(fileName(reference)));
            if (safeToRemove && Files.isRegularFile(original)) {
                try {
                    files.delete(original);
                    removed++;
                } catch (IOException e) {
                    LOG.log(System.Logger.Level.WARNING, "Original weiterhin nicht entfernt: " + original, e);
                }
            }
        }
        return removed;
    }

    /** Referenzen aller Fotos in aktiven Alben; diese Dateien dürfen nie entfernt werden. */
    private Set<String> activeReferences() {
        Set<String> references = new HashSet<>();
        for (UUID albumId : albums.allAlbumIds()) {
            Album album = albums.findById(albumId);
            if (album.deletedAt() == null) {
                for (Photo photo : album.photos()) {
                    addPhotoReferences(references, photo.storageRef(), photo.previewRef());
                }
            }
        }
        return references;
    }

    private static List<String> references(TrashManifest manifest) {
        List<String> references = new ArrayList<>();
        for (PhotoDocument photo : manifest.photos()) {
            addPhotoReferences(references, photo.storageRef(), photo.previewRef());
        }
        return references;
    }

    private static void addPhotoReferences(Collection<String> references, String storageRef, String previewRef) {
        references.add(storageRef);
        if (previewRef != null) {
            references.add(previewRef);
        }
    }

    private List<String> privateReferences(TrashManifest manifest) {
        return manifest.photos().stream().map(PhotoDocument::toPhoto)
                .filter(photo -> !albums.isSharedPhoto(photo.id()))
                .flatMap(photo -> references(photo).stream()).toList();
    }

    private static List<String> references(Photo photo) {
        List<String> references = new ArrayList<>();
        addPhotoReferences(references, photo.storageRef(), photo.previewRef());
        return references;
    }

    private static String fileName(String reference) {
        return Path.of(reference).getFileName().toString();
    }

    /**
     * Wertet jedes Journal aus: Liegt das Foto schon im Papierkorb oder steht es noch im Album, wird
     * das Journal verworfen. Sonst wird das Verschieben abgeschlossen. Scheitert es, bleibt das
     * Journal für den nächsten Start erhalten.
     */
    private int completePhotoRemovals() {
        List<TrashManifest> entries = committedManifests();
        int completed = 0;
        for (Path file : journalFiles()) {
            try {
                PhotoRemovalJournal journal = readJournal(file);
                Photo photo = journal.photo().toPhoto();
                boolean alreadyMoved = entries.stream().anyMatch(entry -> photo.id().equals(entry.photoId())
                        && journal.albumId().equals(entry.albumId()));
                boolean moved = !alreadyMoved && albums.withAlbumLock(journal.albumId(), () -> {
                    if (albumStillContains(journal.albumId(), photo.id())) {
                        return false;
                    }
                    move(manifest(journal.albumId(), photo.id(), photo.title(), Instant.parse(journal.removedAt()),
                            List.of(journal.photo())));
                    return true;
                });
                DataFiles.deleteQuietly(file);
                completed += moved ? 1 : 0;
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Journal für Fotoentfernung nicht ausgewertet: " + file, e);
            }
        }
        return completed;
    }

    private boolean albumStillContains(UUID albumId, UUID photoId) {
        try {
            return albums.findById(albumId).findPhotoById(photoId).isPresent();
        } catch (AlbumNotFound e) {
            LOG.log(System.Logger.Level.WARNING, "Album zum Journal fehlt, Journal wird verworfen: " + albumId);
            return true;
        }
    }

    private static PhotoRemovalJournal readJournal(Path file) throws IOException {
        PhotoRemovalJournal journal = JsonSupport.MAPPER.readValue(file.toFile(), PhotoRemovalJournal.class);
        if (journal.schemaVersion() != PhotoRemovalJournal.CURRENT_SCHEMA_VERSION) {
            throw new IOException("Unbekannte Schema-Version " + journal.schemaVersion());
        }
        return journal;
    }

    /** Journaldateien; Reste abgebrochener Schreibvorgänge (*.tmp) werden dabei entfernt. */
    private List<Path> journalFiles() {
        if (Files.notExists(journalDirectory)) {
            return List.of();
        }
        List<Path> journals = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(journalDirectory)) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                if (name.endsWith(".tmp")) {
                    DataFiles.deleteQuietly(file);
                } else if (name.endsWith(".json")) {
                    journals.add(file);
                }
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Journal nicht lesbar: " + journalDirectory, e);
            throw new PersistenceError("Das Journal des Papierkorbs konnte nicht gelesen werden.", e);
        }
        journals.sort(Comparator.naturalOrder());
        return journals;
    }

    private Path journalFile(UUID albumId, UUID photoId) {
        return journalDirectory.resolve(albumId + "-" + photoId + ".json");
    }

    private int discardIncompleteEntries() {
        int discarded = 0;
        for (Path entry : entryDirectories()) {
            if (Files.notExists(entry.resolve(MANIFEST))) {
                DataFiles.deleteRecursively(entry);
                discarded++;
            }
        }
        return discarded;
    }

    private List<TrashManifest> committedManifests() {
        List<TrashManifest> manifests = new ArrayList<>();
        for (Path entry : entryDirectories()) {
            Path manifestFile = entry.resolve(MANIFEST);
            if (!Files.notExists(manifestFile)) {
                manifests.add(readManifestFile(manifestFile));
            }
        }
        return manifests;
    }

    private List<Path> entryDirectories() {
        if (Files.notExists(trashDirectory)) {
            return List.of();
        }
        List<Path> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(trashDirectory, Files::isDirectory)) {
            stream.forEach(entries::add);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Papierkorb nicht lesbar: " + trashDirectory, e);
            throw new PersistenceError("Der Papierkorb konnte nicht gelesen werden.", e);
        }
        entries.sort(Comparator.naturalOrder());
        return entries;
    }

    private TrashManifest readManifest(UUID entryId) {
        Objects.requireNonNull(entryId, "Papierkorbeintrag fehlt");
        Path manifestFile = trashDirectory.resolve(entryId.toString()).resolve(MANIFEST);
        if (Files.notExists(manifestFile)) {
            throw new PhotoNotFound("Der Papierkorbeintrag wurde nicht gefunden.");
        }
        return readManifestFile(manifestFile);
    }

    private static TrashManifest readManifestFile(Path manifestFile) {
        try {
            TrashManifest manifest = JsonSupport.MAPPER.readValue(manifestFile.toFile(), TrashManifest.class);
            if (manifest.schemaVersion() != TrashManifest.CURRENT_SCHEMA_VERSION) {
                throw new IOException("Unbekannte Schema-Version " + manifest.schemaVersion());
            }
            if (manifest.photoId() != null && manifest.photos().size() != 1) {
                throw new IOException("Fotoeintrag muss genau ein Foto enthalten");
            }
            manifest.toEntry();
            return manifest;
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Papierkorbeintrag beschädigt: " + manifestFile, e);
            throw new PersistenceError("Ein Papierkorbeintrag ist beschädigt.", e);
        }
    }
}
