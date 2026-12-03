package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.AlbumDetails;
import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.port.PhotoStorage;
import de.dhbw.photoalbum.application.service.AlbumApplicationService;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integrationstests gegen das echte Dateisystem in einem temporären Verzeichnis. */
class FileAlbumRepositoryTest {
    private static final Instant CAPTURED = Instant.parse("2026-11-20T10:15:30Z");

    @TempDir
    Path dataDirectory;

    @Test
    void firstStartWithoutDataDirectoryReturnsNoAlbums() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory.resolve("noch-nicht-da"));

        assertEquals(List.of(), repository.findAll());
        assertThrows(AlbumNotFound.class, () -> repository.findById(UUID.randomUUID()));
    }

    @Test
    void savedAlbumIsLoadedCompletelyAfterRestart() {
        Album album = new Album(UUID.randomUUID(), "Sommer in Köln", "Beschreibung mit Ümlaut", 3, null,
                List.of(photo(1, "Dom", "Abends", "preview-1"), photo(2, "Rhein", null, null)));
        new FileAlbumRepository(dataDirectory).save(album);

        Album loaded = new FileAlbumRepository(dataDirectory).findById(album.id());

        assertEquals(album.name(), loaded.name());
        assertEquals(album.description(), loaded.description());
        assertEquals(3, loaded.version());
        assertNull(loaded.deletedAt());
        assertEquals(List.of("Dom", "Rhein"), loaded.photos().stream().map(Photo::title).toList());
        Photo first = loaded.photos().get(0);
        assertEquals(album.photos().get(0).hash(), first.hash());
        assertEquals("photos/1", first.storageRef());
        assertEquals("preview-1", first.previewRef());
        assertEquals(CAPTURED, first.capturedAt());
        assertEquals("Abends", first.description());
        assertNull(loaded.photos().get(1).previewRef());
    }

    @Test
    void savedFileFollowsTheDocumentedFormat() throws IOException {
        Album album = new Album(UUID.randomUUID(), "Format");
        new FileAlbumRepository(dataDirectory).save(album);

        Path file = dataDirectory.resolve("albums").resolve(album.id().toString()).resolve("album.json");
        String json = Files.readString(file, StandardCharsets.UTF_8);

        assertTrue(json.contains("\"schemaVersion\" : 1"), json);
        assertTrue(json.contains("\"name\" : \"Format\""), json);
        assertTrue(json.contains("\"photos\" : [ ]"), json);
    }

    @Test
    void updatedAlbumReplacesTheStoredState() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Alt");
        repository.save(album);

        Album workingCopy = repository.findById(album.id());
        workingCopy.rename("Neu");
        workingCopy.addPhoto(photo(1, "Erstes Foto", null, null));
        repository.save(workingCopy);

        Album loaded = repository.findById(album.id());
        assertEquals("Neu", loaded.name());
        assertEquals(2, loaded.version());
        assertEquals(1, loaded.photoCount());
        assertEquals(List.of(new AlbumSummary(album.id(), "Neu", 1, 2)), repository.findAll());
    }

    @Test
    void deletedAlbumIsHiddenFromListButStillLoadable() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album kept = new Album(UUID.randomUUID(), "Bleibt");
        Album deleted = new Album(UUID.randomUUID(), "Gelöscht");
        repository.save(kept);
        Instant deletedAt = Instant.parse("2026-12-01T08:00:00Z");
        deleted.markAsDeleted(deletedAt, 0);
        repository.save(deleted);

        assertEquals(List.of(kept.id()), repository.findAll().stream().map(AlbumSummary::id).toList());
        assertEquals(deletedAt, repository.findById(deleted.id()).deletedAt());
    }

    @Test
    void loadedAlbumIsAnIsolatedWorkingCopy() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Original");
        repository.save(album);

        repository.findById(album.id()).rename("Nur lokal geändert");

        assertEquals("Original", repository.findById(album.id()).name());
    }

    @Test
    void listIgnoresDirectoriesThatAreNoAlbums() throws IOException {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Echt");
        repository.save(album);
        Files.createDirectories(dataDirectory.resolve("albums").resolve("kein-album"));
        Files.createDirectories(dataDirectory.resolve("albums").resolve(UUID.randomUUID().toString()));

        assertEquals(List.of(album.id()), repository.findAll().stream().map(AlbumSummary::id).toList());
    }

    /** Review #27: Ein vorhandener, aber nicht lesbarer Albumordner ist kein erster Start. */
    @Test
    void albumsPathThatCannotBeListedIsReportedInsteadOfLookingEmpty() throws IOException {
        Files.createDirectories(dataDirectory);
        Files.writeString(dataDirectory.resolve("albums"), "kein Verzeichnis");
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);

        PersistenceError error = assertThrows(PersistenceError.class, repository::findAll);

        assertEquals("Die Alben konnten nicht gelesen werden.", error.getMessage());
    }

    /** Review #27: Eine vorhandene, aber nicht lesbare album.json wird gemeldet, nicht ausgeblendet. */
    @Test
    void albumFileThatCannotBeReadIsReportedInsteadOfNotFound() throws IOException {
        UUID albumId = UUID.randomUUID();
        Files.createDirectories(albumFile(albumId));
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);

        assertThrows(PersistenceError.class, repository::findAll);
        assertThrows(PersistenceError.class, () -> repository.findById(albumId));
        assertThrows(AlbumNotFound.class, () -> repository.findById(UUID.randomUUID()));
    }

    @Test
    void corruptAlbumFileIsReportedAndLeftUntouched() throws IOException {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Wird beschädigt");
        repository.save(album);
        Path file = albumFile(album.id());
        byte[] corrupt = "{ \"schemaVersion\" : 1, kaputt".getBytes(StandardCharsets.UTF_8);
        Files.write(file, corrupt);

        PersistenceError error = assertThrows(PersistenceError.class, () -> repository.findById(album.id()));

        assertEquals("Die gespeicherten Albumdaten sind beschädigt.", error.getMessage());
        assertThrows(PersistenceError.class, repository::findAll);
        assertArrayEquals(corrupt, Files.readAllBytes(file));
    }

    @Test
    void storedAlbumViolatingDomainRulesIsRejected() throws IOException {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Gültig");
        repository.save(album);
        Path file = albumFile(album.id());
        Files.writeString(file, Files.readString(file).replace("\"Gültig\"", "\"   \""));

        assertThrows(PersistenceError.class, () -> repository.findById(album.id()));
    }

    @Test
    void unknownSchemaVersionIsRejected() throws IOException {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        Album album = new Album(UUID.randomUUID(), "Zukunft");
        repository.save(album);
        Path file = albumFile(album.id());
        Files.writeString(file, Files.readString(file).replace("\"schemaVersion\" : 1", "\"schemaVersion\" : 99"));

        PersistenceError error = assertThrows(PersistenceError.class, () -> repository.findById(album.id()));

        assertEquals("Die Albumdaten haben ein unbekanntes Format.", error.getMessage());
    }

    @Test
    void failedCommitKeepsThePreviouslySavedAlbumAndLeavesNoTemporaryFile() throws IOException {
        Album album = new Album(UUID.randomUUID(), "Vorher");
        new FileAlbumRepository(dataDirectory).save(album);
        byte[] before = Files.readAllBytes(albumFile(album.id()));
        FileAlbumRepository failing = new FileAlbumRepository(dataDirectory, (source, target) -> {
            throw new IOException("Datenträger voll (simuliert)");
        });
        Album changed = failing.findById(album.id());
        changed.rename("Nachher");

        assertThrows(PersistenceError.class, () -> failing.save(changed));

        assertArrayEquals(before, Files.readAllBytes(albumFile(album.id())));
        assertEquals("Vorher", new FileAlbumRepository(dataDirectory).findById(album.id()).name());
        assertEquals(List.of("album.json"), fileNamesIn(albumFile(album.id()).getParent()));
    }

    @Test
    void storageWithoutAtomicReplaceRejectsSaving() throws IOException {
        Album album = new Album(UUID.randomUUID(), "Sicher");
        new FileAlbumRepository(dataDirectory).save(album);
        FileAlbumRepository withoutAtomicMove = new FileAlbumRepository(dataDirectory, (source, target) -> {
            throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "simuliert");
        });
        Album changed = withoutAtomicMove.findById(album.id());
        changed.rename("Unsicher");

        PersistenceError error = assertThrows(PersistenceError.class, () -> withoutAtomicMove.save(changed));

        assertEquals("Der Speicherort unterstützt kein sicheres Speichern. Das Album wurde nicht geändert.",
                error.getMessage());
        assertEquals("Sicher", new FileAlbumRepository(dataDirectory).findById(album.id()).name());
        assertEquals(List.of("album.json"), fileNamesIn(albumFile(album.id()).getParent()));
    }

    @Test
    void albumLockSerializesConcurrentOperations() throws Exception {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        UUID albumId = UUID.randomUUID();

        assertEquals(1, maxConcurrentRuns(operation -> repository.withAlbumLock(albumId, operation)));
    }

    @Test
    void nameLockSerializesConcurrentOperations() throws Exception {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);

        assertEquals(1, maxConcurrentRuns(repository::withAlbumNameLock));
    }

    @Test
    void nestedLocksOnTheSameThreadDoNotBlock() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        UUID albumId = UUID.randomUUID();

        String result = repository.withAlbumLock(albumId, () -> repository.withAlbumNameLock(
                () -> repository.withAlbumLock(albumId, () -> "fertig")));

        assertEquals("fertig", result);
    }

    @Test
    void lockIsReleasedWhenTheOperationFails() {
        FileAlbumRepository repository = new FileAlbumRepository(dataDirectory);
        UUID albumId = UUID.randomUUID();

        assertThrows(IllegalStateException.class, () -> repository.withAlbumLock(albumId, () -> {
            throw new IllegalStateException("Fehler in der Operation");
        }));

        assertEquals("wieder frei", repository.withAlbumLock(albumId, () -> "wieder frei"));
    }

    /** Abnahmeszenario 1 (TESTING.md): Ein angelegter Core bleibt nach einem Neustart erhalten. */
    @Test
    void coreCreationIsPersistedAcrossRestart() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T09:00:00Z"), ZoneOffset.UTC);
        AlbumApplicationService firstRun =
                new AlbumApplicationService(new FileAlbumRepository(dataDirectory), new UnusedPhotoStorage(), clock);
        AlbumDetails created = firstRun.createAlbum("  Urlaub 2026  ", "Mit Freunden");
        AlbumDetails duplicateName = firstRun.createAlbum("Urlaub 2026", null);

        AlbumApplicationService secondRun =
                new AlbumApplicationService(new FileAlbumRepository(dataDirectory), new UnusedPhotoStorage(), clock);
        List<String> names = secondRun.listAlbums().stream().map(AlbumSummary::name).sorted().toList();

        assertEquals(List.of("Urlaub 2026", "Urlaub 20261"), names);
        assertEquals("Mit Freunden", secondRun.getAlbum(created.summary().id()).description());
        assertEquals("Urlaub 20261", secondRun.getAlbum(duplicateName.summary().id()).summary().name());
    }

    private Path albumFile(UUID albumId) {
        return dataDirectory.resolve("albums").resolve(albumId.toString()).resolve("album.json");
    }

    private static List<String> fileNamesIn(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    private static Photo photo(int number, String title, String description, String previewRef) {
        String hash = String.format("%064x", number);
        return new Photo(new UUID(0, number), hash, "photos/" + number, CAPTURED, title, description, previewRef);
    }

    /** Startet zwei Threads gleichzeitig unter der Sperre und misst die maximale Überlappung. */
    private static int maxConcurrentRuns(Function<Supplier<Void>, Void> locked) throws Exception {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        Supplier<Void> operation = () -> {
            int now = active.incrementAndGet();
            maxActive.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            active.decrementAndGet();
            return null;
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Void>> runs = List.of(
                    executor.submit(() -> { start.await(); return locked.apply(operation); }),
                    executor.submit(() -> { start.await(); return locked.apply(operation); }));
            start.countDown();
            for (Future<Void> run : runs) {
                run.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        return maxActive.get();
    }

    /** Die Albumfälle dieses Tests greifen nicht auf Fotodateien zu. */
    private static final class UnusedPhotoStorage implements PhotoStorage {
        @Override
        public StagedImage stage(SourceRef source, long maxFileBytes) {
            throw new UnsupportedOperationException();
        }

        @Override
        public StoredPhoto store(StagedImage staged) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void discardStage(StagedImage staged) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void removeStored(StoredPhoto stored) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TrashResult moveToTrash(UUID albumId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void recordPhotoRemoval(UUID albumId, Photo photo) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TrashResult movePhotoToTrash(UUID albumId, Photo photo) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PhotoPage loadPage(UUID albumId, PhotoPageRequest request, SortOrder order) {
            throw new UnsupportedOperationException();
        }

        @Override
        public byte[] readPreview(UUID albumId, String previewRef) {
            throw new UnsupportedOperationException();
        }
    }
}
