package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Löschen und Entfernen über die Anwendungsservices mit allen echten Adaptern (FA-07, FA-09, ADR-003). */
class TrashServiceIntegrationTest {
    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    @Test
    void confirmedAlbumDeletionHidesTheAlbumAndMovesItsPhotosToTheTrash() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Urlaub");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Strand").id());
        AlbumSummary preview = app.albumService.requestDeletion(albumId);

        app.albumService.confirmDeletion(albumId, preview.version());

        AppFixture afterRestart = new AppFixture(dataDirectory, sourceDirectory);
        assertEquals(List.of(), afterRestart.albumService.listAlbums());
        assertEquals(List.of(albumId), afterRestart.trash.findAll().stream().map(e -> e.albumId()).toList());
        assertFalse(afterRestart.exists(photo.storageRef()));
    }

    @Test
    void failedTrashMoveRollsTheAlbumBackAndKeepsAllFiles() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() {
            @Override
            public void copy(Path source, Path target) throws IOException {
                throw new IOException("Datenträger voll (simuliert)");
            }
        });
        UUID albumId = app.createAlbum("Bleibt aktiv");
        Photo photo = app.photo(albumId, app.importPhoto(albumId, "Foto").id());

        assertThrows(StorageError.class, () -> app.albumService.confirmDeletion(albumId, app.version(albumId)));

        Album album = app.albums.findById(albumId);
        assertNull(album.deletedAt());
        assertEquals(1, album.photoCount());
        assertEquals(List.of(albumId), app.albumService.listAlbums().stream().map(AlbumSummary::id).toList());
        assertTrue(app.exists(photo.storageRef()));
        assertTrue(app.exists(photo.previewRef()));
        assertEquals(List.of(), app.trash.findAll());
    }

    @Test
    void removedPhotoLeavesTheAlbumAndLandsInTheTrash() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Photo kept = app.photo(albumId, app.importPhoto(albumId, "Bleibt").id());
        Photo removed = app.photo(albumId, app.importPhoto(albumId, "Geht").id());

        app.photoService.removePhoto(albumId, removed.id(), app.version(albumId));

        assertEquals(List.of(kept.id()), app.albums.findById(albumId).photos().stream().map(Photo::id).toList());
        assertEquals(removed.id(), app.trash.findAll().get(0).photoId());
        assertTrue(app.exists(kept.storageRef()));
        assertFalse(app.exists(removed.storageRef()));
    }

    @Test
    void failedPhotoTrashMoveRestoresThePhotoAtItsPosition() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() {
            @Override
            public void copy(Path source, Path target) throws IOException {
                throw new IOException("Datenträger voll (simuliert)");
            }
        });
        UUID albumId = app.createAlbum("Album");
        UUID first = app.importPhoto(albumId, "Eins").id();
        UUID second = app.importPhoto(albumId, "Zwei").id();

        assertThrows(StorageError.class, () -> app.photoService.removePhoto(albumId, first, app.version(albumId)));

        assertEquals(List.of(first, second), app.albums.findById(albumId).photos().stream().map(Photo::id).toList());
        assertTrue(app.exists(app.photo(albumId, first).storageRef()));
        assertEquals(List.of(), app.trash.findAll());
    }
}
