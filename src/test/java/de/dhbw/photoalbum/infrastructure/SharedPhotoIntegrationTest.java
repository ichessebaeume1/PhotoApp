package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.service.TrashApplicationService;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.domain.VersionConflict;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SharedPhotoIntegrationTest {
    @TempDir Path data;
    @TempDir Path sources;

    @Test
    void sharesOneOriginalAcrossAlbumsAndDeletesItAfterTheLastTrashReference() throws IOException {
        var app = new AppFixture(data, sources);
        UUID first = app.createAlbum("Erstes Album");
        UUID second = app.createAlbum("Zweites Album");
        UUID photoId = app.importPhoto(first, "Originaltitel").id();
        var importedAgain = new AddPhotoCommand(second, TestImages.source(sources.resolve("bild-1.png")),
                "Anderer Titel", null);

        assertEquals(photoId, app.photoService.addPhoto(importedAgain).id());
        assertEquals("Originaltitel", app.photo(second, photoId).title());
        assertThrows(DuplicatePhoto.class, () -> app.photoService.addPhoto(importedAgain));
        try (var originals = Files.list(data.resolve("photos"))) {
            assertEquals(1, originals.count());
        }

        app.photoService.editPhotoMetadata(first, photoId, "Neuer Titel", "Beschreibung", app.version(first));
        app.photoService.editPhotoTags(second, photoId, List.of("Urlaub"), app.version(second));

        var restarted = new AppFixture(data, sources);
        var photo = restarted.photo(first, photoId);
        assertEquals("Neuer Titel", restarted.photo(second, photoId).title());
        assertEquals("Beschreibung", photo.description());
        assertEquals(List.of("Urlaub"), photo.tags());

        restarted.photoService.removePhoto(first, photoId, restarted.version(first));
        var trash = new TrashApplicationService(restarted.albums, restarted.trash, restarted.clock);
        UUID firstEntry = trash.listTrash().getFirst().id();
        trash.restore(firstEntry);
        assertEquals(List.of("Urlaub"), restarted.photo(first, photoId).tags());
        restarted.photoService.removePhoto(first, photoId, restarted.version(first));
        firstEntry = trash.listTrash().getFirst().id();
        assertEquals(photoId, restarted.photo(second, photoId).id());
        assertTrue(restarted.exists(photo.storageRef()));

        restarted.photoService.removePhoto(second, photoId, restarted.version(second));
        UUID secondEntry = trash.listTrash().stream().filter(entry -> entry.albumId().equals(second))
                .findFirst().orElseThrow().id();
        trash.requestPermanentDeletion(secondEntry);
        assertTrue(restarted.exists(photo.storageRef()));
        trash.confirmPermanentDeletion(secondEntry);
        assertTrue(restarted.exists(photo.storageRef()));
        trash.confirmPermanentDeletion(firstEntry);
        assertFalse(restarted.exists(photo.storageRef()));
        assertFalse(restarted.exists(photo.previewRef()));
    }

    @Test
    void importIgnoresSharedMetadataLeftBehindAfterDeletingTheOriginal() throws IOException {
        var app = new AppFixture(data, sources, new FileTrashStorage.FileOperations() {
            @Override
            public void delete(Path file) throws IOException {
                Files.deleteIfExists(file);
                if (file.getParent().equals(data.resolve("previews"))) {
                    throw new IOException("Abbruch nach dem Löschen der Dateien");
                }
            }
        });
        UUID first = app.createAlbum("Erstes Album");
        UUID second = app.createAlbum("Zweites Album");
        UUID photoId = app.importPhoto(first, "Alt").id();
        app.photoService.addExistingPhoto(first, photoId, second);
        var old = app.photo(first, photoId);
        app.photoService.removePhoto(first, photoId, app.version(first));
        app.photoService.removePhoto(second, photoId, app.version(second));
        var entries = app.trash.findAll();
        app.trash.purge(entries.getFirst().id());
        assertThrows(StorageError.class, () -> app.trash.purge(entries.getLast().id()));
        assertFalse(app.exists(old.storageRef()));
        assertTrue(app.exists("shared-photos/" + photoId + ".json"));

        var restarted = new AppFixture(data, sources);
        UUID target = restarted.createAlbum("Neues Album");
        var imported = restarted.photoService.addPhoto(new AddPhotoCommand(target,
                TestImages.source(sources.resolve("bild-1.png")), "Neu", null));
        assertNotEquals(photoId, imported.id());
        var newPhoto = restarted.photo(target, imported.id());
        assertTrue(restarted.exists(newPhoto.storageRef()));
        assertTrue(restarted.exists(newPhoto.previewRef()));
        assertEquals(-1, Files.mismatch(sources.resolve("bild-1.png"), data.resolve(newPhoto.storageRef())));
    }

    @Test
    void sharedMetadataAndTagEditsInvalidateVersionsInBothAlbums() throws IOException {
        var app = new AppFixture(data, sources);
        UUID first = app.createAlbum("Erstes Album");
        UUID second = app.createAlbum("Zweites Album");
        UUID photo = app.importPhoto(first, "Originaltitel").id();
        app.photoService.addExistingPhoto(first, photo, second);
        long firstVersion = app.version(first);
        long secondVersion = app.version(second);

        app.photoService.editPhotoMetadata(first, photo, "Aktueller Titel", null, firstVersion);
        var restarted = new AppFixture(data, sources);
        assertEquals(firstVersion + 1, restarted.version(first));
        assertEquals(secondVersion + 1, restarted.version(second));
        assertThrows(VersionConflict.class, () -> restarted.photoService.editPhotoTags(second, photo,
                List.of("Veraltet"), secondVersion));

        restarted.albumService.renameAlbum(second, "Umbenannt", secondVersion + 1);
        assertEquals(secondVersion + 2, restarted.version(second));
        restarted.photoService.editPhotoTags(second, photo, List.of("Aktuell"), secondVersion + 2);
        assertEquals(firstVersion + 2, restarted.version(first));
        assertEquals(secondVersion + 3, restarted.version(second));
        assertThrows(VersionConflict.class, () -> restarted.photoService.editPhotoMetadata(first, photo,
                "Veralteter Titel", null, firstVersion + 1));
        assertEquals("Aktueller Titel", restarted.photo(first, photo).title());
        assertEquals(List.of("Aktuell"), restarted.photo(first, photo).tags());
    }

    @Test
    void validatesTagsAndCountsMatchesBeforePaging() throws IOException {
        var app = new AppFixture(data, sources);
        UUID album = app.createAlbum("Album");
        UUID first = app.importPhoto(album, "Erstes Foto").id();
        UUID second = app.importPhoto(album, "Zweites Foto").id();
        UUID third = app.importPhoto(album, "Drittes Foto").id();
        app.photoService.editPhotoTags(album, first, List.of(" Urlaub ", "x", "y", "z", "a".repeat(20)), app.version(album));
        app.photoService.editPhotoTags(album, third, List.of("URLAUB"), app.version(album));
        long version = app.version(album);
        for (List<String> invalid : List.of(List.of("Urlaub", "urlaub"), List.of("a".repeat(21)),
                List.of(" "), List.of("a", "b", "c", "d", "e", "f"))) {
            assertThrows(ValidationError.class, () -> app.photoService.editPhotoTags(album, first, invalid, version));
        }
        assertEquals(version, app.version(album));
        assertEquals("Urlaub", app.photo(album, first).tags().getFirst());
        assertEquals(List.of(), app.photo(album, second).tags());

        var page = app.photoService.listPhotos(album, new PhotoPageRequest(0, 1, "urlaub"), SortOrder.ALPHABETICAL);
        assertEquals(List.of(third), page.previews().stream().map(view -> view.id()).toList());
        assertEquals(2, page.totalMatches());
        assertTrue(page.hasMore());
        app.photoService.editPhotoTags(album, third, List.of(), version);
        assertEquals(0, app.photoService.listPhotos(album, new PhotoPageRequest(0, 10, "Winter"),
                SortOrder.ALPHABETICAL).totalMatches());
        assertEquals(1, app.photoService.listPhotos(album, new PhotoPageRequest(0, 10, "urlaub"),
                SortOrder.ALPHABETICAL).totalMatches());
    }
}
