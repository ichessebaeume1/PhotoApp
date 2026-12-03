package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.TrashEntry;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.ValidationError;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Papierkorb-Adapter auf dem echten Dateisystem, inklusive Fehlerinjektion und Wiederanlauf (ADR-003). */
class FileTrashStorageTest {
    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    @Test
    void deletedAlbumIsCopiedVerifiedAndItsOriginalsRemoved() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Reise");
        Photo first = app.photo(albumId, app.importPhoto(albumId, "Eins").id());
        Photo second = app.photo(albumId, app.importPhoto(albumId, "Zwei").id());
        byte[] firstBytes = app.bytes(first.storageRef());
        Album album = app.albums.findById(albumId);
        album.markAsDeleted(AppFixture.NOW, album.version());
        app.albums.save(album);

        TrashResult result = app.storage.moveToTrash(albumId);

        assertFalse(result.cleanupPending());
        assertFalse(app.exists(first.storageRef()));
        assertFalse(app.exists(first.previewRef()));
        assertFalse(app.exists(second.storageRef()));
        TrashEntry entry = app.trash.findAll().get(0);
        assertEquals(albumId, entry.albumId());
        assertTrue(entry.isAlbum());
        assertEquals("Reise", entry.title());
        assertEquals(AppFixture.NOW.plus(AppFixture.RETENTION), entry.expiresAt());
        assertArrayEquals(firstBytes, Files.readAllBytes(trashFile(entry.id(), first.id().toString())));
    }

    @Test
    void removedPhotoKeepsItsMetadataInTheTrash() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Sonnenuntergang").id());

        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));

        TrashEntry entry = app.trash.findAll().get(0);
        assertEquals(photo.id(), entry.photoId());
        assertEquals("Sonnenuntergang", entry.title());
        Photo inTrash = app.trash.findPhoto(entry.id());
        assertEquals(photo.hash(), inTrash.hash());
        assertEquals(photo.storageRef(), inTrash.storageRef());
        assertEquals(photo.previewRef(), inTrash.previewRef());
        assertFalse(app.exists(photo.storageRef()));
    }

    @Test
    void failureBeforeCommitKeepsAllOriginalsAndCreatesNoEntry() throws IOException {
        AtomicInteger copies = new AtomicInteger();
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() {
            @Override
            public void copy(Path source, Path target) throws IOException {
                if (copies.incrementAndGet() == 3) {
                    throw new IOException("Datenträger voll (simuliert)");
                }
                FileTrashStorage.FileOperations.super.copy(source, target);
            }
        });
        UUID albumId = app.createAlbum("Bleibt");
        Photo first = app.photo(albumId, app.importPhoto(albumId, "Eins").id());
        Photo second = app.photo(albumId, app.importPhoto(albumId, "Zwei").id());
        Album album = app.albums.findById(albumId);
        album.markAsDeleted(AppFixture.NOW, album.version());
        app.albums.save(album);

        assertThrows(StorageError.class, () -> app.storage.moveToTrash(albumId));

        assertTrue(app.exists(first.storageRef()));
        assertTrue(app.exists(first.previewRef()));
        assertTrue(app.exists(second.storageRef()));
        assertEquals(List.of(), app.trash.findAll());
        assertEquals(0, entriesIn(dataDirectory.resolve("trash")));
    }

    @Test
    void failedCleanupAfterCommitIsReportedAndFinishedByRecovery() throws IOException {
        AppFixture failingDelete = new AppFixture(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() {
            @Override
            public void delete(Path file) throws IOException {
                throw new IOException("Datei gesperrt (simuliert)");
            }
        });
        UUID albumId = failingDelete.createAlbum("Album");
        Photo photo = failingDelete.photo(albumId, failingDelete.importPhoto(albumId, "Foto").id());
        Album album = failingDelete.albums.findById(albumId);
        album.removePhoto(photo.id());
        failingDelete.albums.save(album);

        TrashResult result = failingDelete.storage.movePhotoToTrash(albumId, photo);

        assertTrue(result.cleanupPending());
        assertEquals(1, failingDelete.trash.findAll().size());
        assertTrue(failingDelete.exists(photo.storageRef()));

        FileTrashStorage.RecoveryResult recovery = new AppFixture(dataDirectory, sourceDirectory).trash.recover();

        assertEquals(2, recovery.removedLeftoverFiles());
        assertFalse(failingDelete.exists(photo.storageRef()));
        assertFalse(failingDelete.exists(photo.previewRef()));
    }

    @Test
    void restoreCopiesByteIdenticalFilesBackAndPurgeKeepsThemOnceActive() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Zurück").id());
        byte[] original = app.bytes(photo.storageRef());
        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();

        app.trash.copyForRestore(entryId);
        assertEquals(1, app.trash.findAll().size(), "Eintrag bleibt bis zum Speichern erhalten");
        Album album = app.albums.findById(albumId);
        album.addPhoto(app.trash.findPhoto(entryId));
        app.albums.save(album);
        app.trash.purge(entryId);

        assertArrayEquals(original, app.bytes(photo.storageRef()));
        assertTrue(app.exists(photo.previewRef()));
        assertEquals(List.of(), app.trash.findAll());
        assertEquals(1, app.albums.findById(albumId).photoCount());
    }

    /** Simuliert einen Absturz: anders als ein StorageError löst er im Service kein Zurücksetzen aus. */
    private static final class SimulatedCrash extends RuntimeException {
        SimulatedCrash() {
            super("Simulierter Absturz");
        }
    }

    /** Review #27: Absturz nach dem Speichern des Albums ohne Foto, aber vor dem Papierkorb-Commit. */
    @Test
    void recoveryCompletesAPhotoRemovalInterruptedAfterTheAlbumWasSaved() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() {
            @Override
            public void copy(Path source, Path target) {
                throw new SimulatedCrash();
            }
        });
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Entfernt").id());

        assertThrows(SimulatedCrash.class, () -> app.photoService.removePhoto(albumId, photo.id(), app.version(albumId)));
        assertEquals(0, app.albums.findById(albumId).photoCount(), "Album ist bereits ohne das Foto gespeichert");
        assertEquals(List.of(), app.trash.findAll());

        AppFixture restarted = new AppFixture(dataDirectory, sourceDirectory);
        FileTrashStorage.RecoveryResult result = restarted.trash.recover();

        assertEquals(1, result.completedPhotoRemovals());
        TrashEntry entry = restarted.trash.findAll().get(0);
        assertEquals(photo.id(), entry.photoId());
        assertEquals(AppFixture.NOW, entry.deletedAt());
        Photo inTrash = restarted.trash.findPhoto(entry.id());
        assertEquals("Entfernt", inTrash.title());
        assertEquals(photo.hash(), inTrash.hash());
        assertFalse(restarted.exists(photo.storageRef()), "Original liegt jetzt im Papierkorb");
        assertEquals(0, entriesIn(dataDirectory.resolve("trash-journal")));
    }

    /** Review #27: Absturz nach dem Journal, aber vor dem Speichern des Albums; das Foto bleibt aktiv. */
    @Test
    void recoveryDiscardsTheJournalWhenTheAlbumStillContainsThePhoto() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Bleibt").id());
        app.trash.recordPhotoRemoval(albumId, photo);

        FileTrashStorage.RecoveryResult result = new AppFixture(dataDirectory, sourceDirectory).trash.recover();

        assertEquals(new FileTrashStorage.RecoveryResult(0, 0, 0, 0), result);
        assertEquals(1, app.albums.findById(albumId).photoCount());
        assertTrue(app.exists(photo.storageRef()));
        assertEquals(List.of(), app.trash.findAll());
        assertEquals(0, entriesIn(dataDirectory.resolve("trash-journal")));
    }

    /** Absturz nach dem Papierkorb-Commit, bevor das Journal gelöscht wurde: kein zweiter Eintrag. */
    @Test
    void recoveryDropsTheJournalOfAnAlreadyCommittedPhotoRemoval() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Weg").id());
        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));
        assertEquals(0, entriesIn(dataDirectory.resolve("trash-journal")), "Journal ist nach dem Commit erledigt");
        app.trash.recordPhotoRemoval(albumId, photo);

        FileTrashStorage.RecoveryResult result = app.trash.recover();

        assertEquals(0, result.completedPhotoRemovals());
        assertEquals(1, app.trash.findAll().size());
        assertEquals(0, entriesIn(dataDirectory.resolve("trash-journal")));
    }

    /** Review #27, Regression: Album löschen → endgültig löschen → Neustart; das Album kommt nicht zurück. */
    @Test
    void purgedAlbumStaysGoneAfterRestart() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Weg damit");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Foto").id());
        app.albumService.confirmDeletion(albumId, app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();

        app.trash.purge(entryId);
        AppFixture restarted = new AppFixture(dataDirectory, sourceDirectory);
        FileTrashStorage.RecoveryResult result = restarted.trash.recover();

        assertEquals(new FileTrashStorage.RecoveryResult(0, 0, 0, 0), result);
        assertEquals(List.of(), restarted.trash.findAll());
        assertEquals(List.of(), restarted.albums.allAlbumIds());
        assertThrows(AlbumNotFound.class, () -> restarted.albums.findById(albumId));
        assertFalse(restarted.exists(photo.storageRef()));
        assertFalse(restarted.exists(photo.previewRef()));
    }

    /** Ein zwischenzeitlich wieder aktives Album wird beim endgültigen Löschen des Eintrags nicht entfernt. */
    @Test
    void purgeOfAnAlbumEntryKeepsTheAlbumOnceItIsActiveAgain() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Zurück");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Foto").id());
        app.albumService.confirmDeletion(albumId, app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();

        app.trash.copyForRestore(entryId);
        Album deleted = app.albums.findById(albumId);
        app.albums.save(new Album(albumId, deleted.name(), deleted.description(), deleted.version() + 1, null,
                deleted.photos()));
        app.trash.purge(entryId);

        assertEquals(1, app.albums.findById(albumId).photoCount());
        assertTrue(app.exists(photo.storageRef()));
        assertEquals(List.of(), app.trash.findAll());
    }

    /** Review #27: Fehlt eine Kopie, meldet das Zurückkopieren einen Fehler und stellt nichts teilweise her. */
    @Test
    void restoreWithAMissingCopyFailsWithoutRestoringAnyFile() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Unvollständig").id());
        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();
        Files.delete(trashFile(entryId, photo.id().toString()));

        assertThrows(StorageError.class, () -> app.trash.copyForRestore(entryId));

        assertFalse(app.exists(photo.storageRef()));
        assertFalse(app.exists(photo.previewRef()), "auch die vorhandene Vorschau wird nicht zurückkopiert");
        assertEquals(List.of(entryId), app.trash.findAll().stream().map(TrashEntry::id).toList());
    }

    @Test
    void purgeDeletesTheEntryPermanently() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Weg").id());
        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();

        app.trash.purge(entryId);

        assertEquals(List.of(), app.trash.findAll());
        assertEquals(0, entriesIn(dataDirectory.resolve("trash")));
        assertFalse(app.exists(photo.storageRef()));
        assertThrows(PhotoNotFound.class, () -> app.trash.findPhoto(entryId));
        assertThrows(PhotoNotFound.class, () -> app.trash.copyForRestore(entryId));
    }

    @Test
    void recoveryDiscardsIncompleteEntriesWithoutTouchingOriginals() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Bleibt").id());
        Path incomplete = dataDirectory.resolve("trash").resolve(UUID.randomUUID().toString()).resolve("files");
        Files.createDirectories(incomplete);
        Files.copy(dataDirectory.resolve(photo.storageRef()), incomplete.resolve(photo.id().toString()));

        FileTrashStorage.RecoveryResult result = app.trash.recover();

        assertEquals(new FileTrashStorage.RecoveryResult(1, 0, 0, 0), result);
        assertEquals(0, entriesIn(dataDirectory.resolve("trash")));
        assertTrue(app.exists(photo.storageRef()));
    }

    @Test
    void recoveryResumesTheTrashMoveOfAnAlbumDeletedBeforeACrash() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Halb gelöscht");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Foto").id());
        Album album = app.albums.findById(albumId);
        album.markAsDeleted(AppFixture.NOW, album.version());
        app.albums.save(album);

        FileTrashStorage.RecoveryResult result = app.trash.recover();

        assertEquals(1, result.resumedAlbumMoves());
        assertEquals(albumId, app.trash.findAll().get(0).albumId());
        assertFalse(app.exists(photo.storageRef()));
        assertEquals(new FileTrashStorage.RecoveryResult(0, 0, 0, 0), app.trash.recover());
    }

    @Test
    void recoveryNeverRemovesFilesOfActiveAlbums() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Wieder aktiv").id());
        app.photoService.removePhoto(albumId, photo.id(), app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();
        app.trash.copyForRestore(entryId);
        Album album = app.albums.findById(albumId);
        album.addPhoto(app.trash.findPhoto(entryId));
        app.albums.save(album);

        app.trash.recover();

        assertTrue(app.exists(photo.storageRef()), "Absturz zwischen Speichern und purge");
        assertTrue(app.exists(photo.previewRef()));
    }

    @Test
    void albumEntryIsNotASinglePhoto() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        app.importPhoto(albumId, "Foto");
        app.albumService.confirmDeletion(albumId, app.version(albumId));
        TrashEntry entry = app.trash.findAll().get(0);

        assertNull(entry.photoId());
        assertThrows(ValidationError.class, () -> app.trash.findPhoto(entry.id()));
    }

    @Test
    void corruptManifestIsReported() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        UUID photoId = app.importPhoto(albumId, "Foto").id();
        app.photoService.removePhoto(albumId, photoId, app.version(albumId));
        UUID entryId = app.trash.findAll().get(0).id();
        Files.writeString(dataDirectory.resolve("trash").resolve(entryId.toString()).resolve("manifest.json"), "{ kaputt");

        assertThrows(PersistenceError.class, app.trash::findAll);
    }

    /** Review #27: Ein nicht lesbares Manifest wird gemeldet; der Wiederanlauf löscht den Eintrag nicht. */
    @Test
    void unreadableManifestIsReportedAndTheEntryIsKept() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        UUID photoId = app.importPhoto(albumId, "Foto").id();
        app.photoService.removePhoto(albumId, photoId, app.version(albumId));
        Path entry = dataDirectory.resolve("trash").resolve(app.trash.findAll().get(0).id().toString());
        Files.delete(entry.resolve("manifest.json"));
        Files.createDirectory(entry.resolve("manifest.json"));

        assertThrows(PersistenceError.class, app.trash::findAll);
        assertThrows(PersistenceError.class, app.trash::recover);
        assertTrue(Files.isDirectory(entry.resolve("files")), "Eintrag bleibt erhalten");
    }

    @Test
    void emptyTrashOnFirstStart() {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);

        assertEquals(List.of(), app.trash.findAll());
        assertEquals(new FileTrashStorage.RecoveryResult(0, 0, 0, 0), app.trash.recover());
    }

    private Path trashFile(UUID entryId, String fileName) {
        return dataDirectory.resolve("trash").resolve(entryId.toString()).resolve("files").resolve(fileName);
    }

    private static long entriesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return 0;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.count();
        }
    }
}
