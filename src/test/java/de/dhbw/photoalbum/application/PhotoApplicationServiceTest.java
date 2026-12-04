package de.dhbw.photoalbum.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.service.PhotoApplicationService;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.ImageFacts;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.ValidationError;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PhotoApplicationServiceTest {
    private final InMemoryAlbumRepository albums = new InMemoryAlbumRepository();
    private final StubPhotoStorage photos = new StubPhotoStorage();
    private final PhotoApplicationService service = new PhotoApplicationService(
            albums, photos, staged -> new ImageFacts(100, "PNG"), staged -> photos.hash);
    private UUID albumId;

    @BeforeEach
    void createAlbum() {
        Album album = new Album(UUID.randomUUID(), "Album");
        albums.save(album);
        albumId = album.id();
    }

    @Test
    void validatesTitleBeforeStagingAndPreservesAlbumState() {
        assertThrows(ValidationError.class, () -> service.addPhoto(command("  ")));
        assertEquals(0, photos.stageCount);
        assertEquals(0, albums.findById(albumId).photoCount());
        assertEquals(0, albums.findById(albumId).version());
    }

    @Test
    void importsSnapshotAndPersistsPhotoWithViewMetadata() {
        PhotoView result = service.addPhoto(command("  A\u0308  "));

        assertEquals("Ä", result.title());
        assertEquals("preview/1", result.previewRef());
        Album saved = albums.findById(albumId);
        assertEquals(1, saved.photoCount());
        assertEquals(1, saved.version());
        assertEquals(1, photos.discardCount);
    }

    @Test
    void photoDescriptionIsReturnedForDisplayAndCanBeUpdated() {
        PhotoView added = service.addPhoto(new AddPhotoCommand(
                albumId, new SourceRef(URI.create("file:///source.png")), "Titel", "Erste Beschreibung"));
        assertEquals("Erste Beschreibung", added.description());

        PhotoView updated = service.editPhotoMetadata(
                albumId, added.id(), "Titel", "Neue Beschreibung", albums.findById(albumId).version());

        assertEquals("Neue Beschreibung", updated.description());
        assertEquals("Neue Beschreibung", albums.findById(albumId).photos().get(0).description());
    }

    @Test
    void duplicateIsRejectedBeforeStorageAndLeavesAlbumUnchanged() {
        Photo existing = new Photo(new UUID(0, 77), photos.hash, "stored/existing",
                Instant.EPOCH, "Vorhanden", null);
        albums.save(new Album(albumId, "Album", null, 0, null, List.of(existing)));

        assertThrows(DuplicatePhoto.class, () -> service.addPhoto(command("Neu")));
        assertEquals(0, photos.storeCount);
        assertEquals(1, photos.discardCount);
        assertEquals(1, albums.findById(albumId).photoCount());
        assertEquals(0, albums.findById(albumId).version());
    }

    @Test
    void removedPhotoIsHandedToTheTrashWithItsMetadata() {
        PhotoView added = service.addPhoto(command("Für den Papierkorb"));
        long version = albums.findById(albumId).version();

        service.removePhoto(albumId, added.id(), version);

        assertEquals(1, photos.recordRemovalCount);
        assertEquals(added.id(), photos.lastTrashedPhoto.id());
        assertEquals("Für den Papierkorb", photos.lastTrashedPhoto.title());
        assertEquals(0, albums.findById(albumId).photoCount());
    }

    /** Review #27: Scheitert das Journal, wird weder das Album gespeichert noch der Papierkorb berührt. */
    @Test
    void failedRemovalJournalLeavesAlbumAndTrashUntouched() {
        PhotoView added = service.addPhoto(command("Bleibt"));
        long version = albums.findById(albumId).version();
        photos.failRecordPhotoRemoval = true;

        assertThrows(StorageError.class, () -> service.removePhoto(albumId, added.id(), version));

        assertEquals(1, albums.findById(albumId).photoCount());
        assertEquals(version, albums.findById(albumId).version());
        assertEquals(0, photos.movePhotoCount);
    }

    @Test
    void failedMetadataCommitCleansUpStoredFileAndDoesNotPersistPhoto() {
        albums.failNextSave = true;

        assertThrows(PersistenceError.class, () -> service.addPhoto(command("Titel")));

        assertEquals(1, photos.storeCount);
        assertEquals(1, photos.removeStoredCount);
        assertEquals(1, photos.discardCount);
        assertEquals(0, albums.findById(albumId).photoCount());
        assertEquals(0, albums.findById(albumId).version());
    }

    @Test
    void failedPhotoTrashMoveRestoresPhotoAndOriginalOrder() {
        Photo first = new Photo(new UUID(0, 81), "1".repeat(64), "stored/1",
                Instant.EPOCH, "Erstes", null);
        Photo second = new Photo(new UUID(0, 82), "2".repeat(64), "stored/2",
                Instant.EPOCH, "Zweites", null);
        albums.save(new Album(albumId, "Album", null, 3, null, List.of(first, second)));
        photos.failMovePhotoToTrash = true;

        assertThrows(StorageError.class, () -> service.removePhoto(albumId, second.id(), 3));

        Album restored = albums.findById(albumId);
        assertEquals(List.of(first, second), restored.photos());
        assertEquals(5, restored.version());
    }

    @Test
    void stalePhotoMetadataEditDoesNotChangeAlbum() {
        Photo existing = new Photo(new UUID(0, 91), "3".repeat(64), "stored/3",
                Instant.EPOCH, "Alt", null);
        albums.save(new Album(albumId, "Album", null, 2, null, List.of(existing)));

        assertThrows(de.dhbw.photoalbum.domain.VersionConflict.class,
                () -> service.editPhotoMetadata(albumId, existing.id(), "Neu", null, 1));
        assertEquals("Alt", albums.findById(albumId).photos().get(0).title());
        assertEquals(2, albums.findById(albumId).version());
    }

    /** AK-08.3 und AK-08.5: Titel mit 100 Zeichen gültig, 101 Zeichen abgelehnt ohne Änderung. */
    @Test
    void photoTitleBoundariesWhenEditingMetadata() {
        Photo existing = new Photo(new UUID(0, 92), "4".repeat(64), "stored/4", Instant.EPOCH, "Alt", null);
        albums.save(new Album(albumId, "Album", null, 0, null, List.of(existing)));

        assertThrows(ValidationError.class,
                () -> service.editPhotoMetadata(albumId, existing.id(), "t".repeat(101), null, 0));
        assertEquals("Alt", albums.findById(albumId).photos().get(0).title());
        assertEquals(0, albums.findById(albumId).version());

        PhotoView edited = service.editPhotoMetadata(albumId, existing.id(), "t".repeat(100), "d".repeat(500), 0);
        assertEquals(100, edited.title().length());
        assertEquals(1, albums.findById(albumId).version());
    }

    /** AK-03.1: In ein gelöschtes Album wird nichts importiert, es entsteht kein Snapshot. */
    @Test
    void importIntoDeletedAlbumIsRejectedBeforeStaging() {
        Album album = albums.findById(albumId);
        album.markAsDeleted(Instant.EPOCH, 0);
        albums.save(album);

        assertThrows(de.dhbw.photoalbum.application.error.AlbumNotFound.class,
                () -> service.addPhoto(command("Foto")));

        assertEquals(0, photos.stageCount);
        assertEquals(0, albums.findById(albumId).photoCount());
    }

    /** Veraltete Bestätigung beim Entfernen: Foto bleibt, nichts wandert in den Papierkorb. */
    @Test
    void staleRemovalKeepsThePhotoAndDoesNotTouchTheTrash() {
        Photo existing = new Photo(new UUID(0, 93), "5".repeat(64), "stored/5", Instant.EPOCH, "Bleibt", null);
        albums.save(new Album(albumId, "Album", null, 4, null, List.of(existing)));

        assertThrows(de.dhbw.photoalbum.domain.VersionConflict.class,
                () -> service.removePhoto(albumId, existing.id(), 3));

        assertEquals(List.of(existing), albums.findById(albumId).photos());
        assertEquals(4, albums.findById(albumId).version());
        assertEquals(0, photos.movePhotoCount);
    }

    private AddPhotoCommand command(String title) {
        return new AddPhotoCommand(albumId, new SourceRef(URI.create("file:///source.png")), title, null);
    }
}
