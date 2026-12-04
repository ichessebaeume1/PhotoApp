package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.infrastructure.AlbumDocument.PhotoDocument;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Speichert jedes Album als {@code <datenverzeichnis>/albums/<albumId>/album.json} (ADR-002).
 * Geschrieben wird immer zuerst in eine temporäre Datei im selben Verzeichnis, die nach dem
 * Flush atomar die alte Datei ersetzt. Ein Fehler lässt die bisher gespeicherten Daten gültig.
 * Sperrdateien liegen unter {@code <datenverzeichnis>/locks/}.
 */
public final class FileAlbumRepository implements AlbumRepository {
    private static final System.Logger LOG = System.getLogger(FileAlbumRepository.class.getName());
    private static final String ALBUM_FILE = "album.json";
    private static final String NAME_LOCK = "album-names";

    /** Ersetzt eine Datei; die Standardvariante verlangt einen atomaren Austausch. */
    @FunctionalInterface
    interface FileMover {
        void move(Path source, Path target) throws IOException;
    }

    private final Path albumsDirectory;
    private final Path dataDirectory;
    private final Path sharedPhotosDirectory;
    private final FileLocks locks;
    private final FileMover mover;

    /** @param dataDirectory Wurzel der App-Daten; wird bei Bedarf angelegt */
    public FileAlbumRepository(Path dataDirectory) {
        this(dataDirectory, FileAlbumRepository::replaceAtomically);
    }

    /** Für Tests mit Fehlerinjektion beim Commit-Schritt. */
    FileAlbumRepository(Path dataDirectory, FileMover mover) {
        Objects.requireNonNull(dataDirectory, "Datenverzeichnis fehlt");
        this.dataDirectory = dataDirectory.toAbsolutePath().normalize();
        this.albumsDirectory = dataDirectory.resolve("albums");
        this.sharedPhotosDirectory = dataDirectory.resolve("shared-photos");
        this.locks = new FileLocks(dataDirectory.resolve("locks"));
        this.mover = Objects.requireNonNull(mover, "FileMover fehlt");
    }

    @Override
    public Album findById(UUID albumId) {
        Objects.requireNonNull(albumId, "Album-ID fehlt");
        return read(albumFile(albumId), albumId);
    }

    /** Liefert aktive Alben in stabiler, technischer Reihenfolge (nach ID); keine fachliche Sortierung. */
    @Override
    public List<AlbumSummary> findAll() {
        List<AlbumSummary> result = new ArrayList<>();
        for (UUID albumId : allAlbumIds()) {
            Album album = read(albumFile(albumId), albumId);
            if (album.deletedAt() == null) {
                result.add(new AlbumSummary(album.id(), album.name(), album.photoCount(), album.version()));
            }
        }
        return List.copyOf(result);
    }

    /**
     * Alle gespeicherten Album-IDs einschließlich gelöschter Alben, sortiert; für den Wiederanlauf.
     * Nur nachweislich fehlende Daten gelten als „kein Album“. Ein vorhandener, aber nicht lesbarer
     * Pfad wird als {@link PersistenceError} gemeldet und nicht wie ein erster Start behandelt.
     */
    List<UUID> allAlbumIds() {
        if (Files.notExists(albumsDirectory)) {
            return List.of();
        }
        List<UUID> ids = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(albumsDirectory)) {
            for (Path entry : entries) {
                UUID albumId = parseAlbumId(entry.getFileName().toString());
                if (albumId != null && !Files.isRegularFile(entry) && !Files.notExists(entry.resolve(ALBUM_FILE))) {
                    ids.add(albumId);
                }
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Albumverzeichnis nicht lesbar: " + albumsDirectory, e);
            throw new PersistenceError("Die Alben konnten nicht gelesen werden.", e);
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }

    /**
     * Entfernt ein als gelöscht gespeichertes Album endgültig; für das endgültige Löschen aus dem
     * Papierkorb. Aktive Alben bleiben unberührt, ein bereits entferntes Album ist kein Fehler.
     *
     * @return {@code true}, wenn die Albumdatei entfernt wurde
     */
    boolean removeDeletedAlbum(UUID albumId) {
        return withAlbumLock(albumId, () -> {
            Path file = albumFile(albumId);
            if (Files.notExists(file) || read(file, albumId).deletedAt() == null) {
                return false;
            }
            try {
                Files.delete(file);
            } catch (NoSuchFileException e) {
                return false;
            } catch (IOException e) {
                LOG.log(System.Logger.Level.ERROR, "Album nicht endgültig gelöscht: " + file, e);
                throw new PersistenceError("Das Album konnte nicht endgültig gelöscht werden.", e);
            }
            DataFiles.deleteRecursively(file.getParent());
            return true;
        });
    }

    @Override
    public <T> T withAlbumNameLock(Supplier<T> operation) {
        return locks.withLock(NAME_LOCK, operation);
    }

    @Override
    public <T> T withAlbumLock(UUID albumId, Supplier<T> operation) {
        Objects.requireNonNull(albumId, "Album-ID fehlt");
        return withPhotoLock(operation);
    }

    public <T> T withPhotoLock(Supplier<T> operation) {
        return locks.withLock("album-photos", operation);
    }

    @Override
    public Optional<Photo> findReusablePhotoByHash(String hash) {
        for (UUID id : allAlbumIds()) {
            Album album = findById(id);
            if (album.deletedAt() == null) {
                Optional<Photo> found = album.photos().stream().filter(photo -> photo.hash().equals(hash))
                        .filter(this::hasReadableFiles).findFirst();
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        if (Files.notExists(sharedPhotosDirectory)) {
            return Optional.empty();
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(sharedPhotosDirectory, "*.json")) {
            for (Path file : entries) {
                var document = JsonSupport.MAPPER.readValue(file.toFile(), AlbumDocument.PhotoDocument.class);
                Photo shared = document.toPhoto();
                if (shared.hash().equals(hash) && hasReadableFiles(shared)) {
                    return Optional.of(shared);
                }
            }
        } catch (IOException e) {
            throw corrupted(sharedPhotosDirectory, e);
        }
        return Optional.empty();
    }

    private boolean hasReadableFiles(Photo photo) {
        return isReadableFile(photo.storageRef())
                && (photo.previewRef() == null || isReadableFile(photo.previewRef()));
    }

    private boolean isReadableFile(String reference) {
        Path path = DataFiles.resolveReference(dataDirectory, reference);
        return Files.isRegularFile(path) && Files.isReadable(path);
    }

    @Override
    public void sharePhoto(Photo photo) {
        if (!isSharedPhoto(photo.id())) {
            writeSharedPhoto(photo, 0);
        }
    }

    @Override
    public boolean updateSharedPhoto(Photo photo) {
        PhotoDocument current = findSharedDocument(photo);
        if (current == null) {
            return false;
        }
        writeSharedPhoto(photo, Math.incrementExact(current.revision()));
        return true;
    }

    boolean isSharedPhoto(UUID photoId) {
        return !Files.notExists(sharedPhotoFile(photoId));
    }

    void removeSharedPhoto(UUID photoId) throws IOException {
        Files.deleteIfExists(sharedPhotoFile(photoId));
    }

    Photo resolveSharedPhoto(Photo photo) {
        PhotoDocument shared = findSharedDocument(photo);
        return shared == null ? photo : shared.toPhoto();
    }

    private PhotoDocument resolveSharedDocument(PhotoDocument saved) {
        PhotoDocument shared = findSharedDocument(saved.toPhoto());
        return shared == null ? saved : shared;
    }

    private PhotoDocument findSharedDocument(Photo photo) {
        Path file = sharedPhotoFile(photo.id());
        try {
            var document = JsonSupport.MAPPER.readValue(Files.readAllBytes(file), PhotoDocument.class);
            Photo shared = document.toPhoto();
            if (!shared.id().equals(photo.id()) || !shared.hash().equals(photo.hash())
                    || !shared.storageRef().equals(photo.storageRef())
                    || !Objects.equals(shared.previewRef(), photo.previewRef())) {
                throw new IOException("Gemeinsames Foto passt nicht zur Albumzuordnung");
            }
            return document;
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException | RuntimeException e) {
            throw corrupted(file, e);
        }
    }

    private void writeSharedPhoto(Photo photo, long revision) {
        try {
            DataFiles.writeAtomically(sharedPhotoFile(photo.id()), path ->
                    JsonSupport.MAPPER.writeValue(path.toFile(), PhotoDocument.from(photo, revision)));
        } catch (IOException e) {
            throw new PersistenceError("Die gemeinsamen Fotodaten konnten nicht gespeichert werden.", e);
        }
    }

    private Path sharedPhotoFile(UUID photoId) {
        return sharedPhotosDirectory.resolve(photoId + ".json");
    }

    @Override
    public void save(Album album) {
        Objects.requireNonNull(album, "Album fehlt");
        Path directory = albumsDirectory.resolve(album.id().toString());
        Path target = directory.resolve(ALBUM_FILE);
        Path temporary = null;
        try {
            boolean hasSharedPhotos = !Files.notExists(sharedPhotosDirectory);
            List<PhotoDocument> documents = album.photos().stream().map(photo -> {
                PhotoDocument shared = hasSharedPhotos ? findSharedDocument(photo) : null;
                return shared == null ? PhotoDocument.from(photo) : shared;
            }).toList();
            byte[] json = JsonSupport.MAPPER.writeValueAsBytes(AlbumDocument.from(album, documents));
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, "album-", ".json.tmp");
            writeAndFlush(temporary, json);
            mover.move(temporary, target);
        } catch (AtomicMoveNotSupportedException e) {
            LOG.log(System.Logger.Level.ERROR, "Atomarer Austausch nicht unterstützt: " + target, e);
            throw new PersistenceError(
                    "Der Speicherort unterstützt kein sicheres Speichern. Das Album wurde nicht geändert.", e);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Album konnte nicht gespeichert werden: " + target, e);
            throw new PersistenceError("Das Album konnte nicht gespeichert werden.", e);
        } finally {
            deleteTemporary(temporary);
        }
    }

    private Album read(Path file, UUID expectedId) {
        byte[] content;
        try {
            content = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            throw new AlbumNotFound("Das Album wurde nicht gefunden.");
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Albumdatei nicht lesbar: " + file, e);
            throw new PersistenceError("Das Album konnte nicht gelesen werden.", e);
        }
        AlbumDocument document;
        try {
            document = JsonSupport.MAPPER.readValue(content, AlbumDocument.class);
        } catch (IOException e) {
            throw corrupted(file, e);
        }
        if (document.schemaVersion() != AlbumDocument.CURRENT_SCHEMA_VERSION) {
            LOG.log(System.Logger.Level.ERROR, "Unbekannte Schema-Version " + document.schemaVersion() + ": " + file);
            throw new PersistenceError("Die Albumdaten haben ein unbekanntes Format.");
        }
        if (!expectedId.equals(document.id())) {
            throw corrupted(file, new IllegalStateException("Album-ID passt nicht zum Verzeichnis"));
        }
        try {
            return Files.notExists(sharedPhotosDirectory)
                    ? document.toAlbum(photo -> photo)
                    : document.toAlbum(this::resolveSharedDocument);
        } catch (RuntimeException e) {
            throw corrupted(file, e);
        }
    }

    private static PersistenceError corrupted(Path file, Exception cause) {
        LOG.log(System.Logger.Level.ERROR, "Albumdatei beschädigt: " + file, cause);
        return new PersistenceError("Die gespeicherten Albumdaten sind beschädigt.", cause);
    }

    private Path albumFile(UUID albumId) {
        return albumsDirectory.resolve(albumId.toString()).resolve(ALBUM_FILE);
    }

    private static UUID parseAlbumId(String directoryName) {
        try {
            UUID id = UUID.fromString(directoryName);
            return id.toString().equals(directoryName) ? id : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void writeAndFlush(Path file, byte[] content) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static void replaceAtomically(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void deleteTemporary(Path temporary) {
        if (temporary == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Temporäre Datei bleibt zurück: " + temporary, e);
        }
    }
}
