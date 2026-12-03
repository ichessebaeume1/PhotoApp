package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.service.AlbumApplicationService;
import de.dhbw.photoalbum.application.service.PhotoApplicationService;
import de.dhbw.photoalbum.domain.Photo;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/** Baut alle Dateisystem-Adapter und Services so zusammen wie beim Anwendungsstart. */
final class AppFixture {
    static final Instant NOW = Instant.parse("2026-12-03T09:00:00Z");
    static final Duration RETENTION = Duration.ofDays(30);

    final Path dataDirectory;
    final Path sourceDirectory;
    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final FileAlbumRepository albums;
    final FileTrashStorage trash;
    final FilePhotoStorage storage;
    final AlbumApplicationService albumService;
    final PhotoApplicationService photoService;
    private int imageNumber;

    AppFixture(Path dataDirectory, Path sourceDirectory) {
        this(dataDirectory, sourceDirectory, new FileTrashStorage.FileOperations() { });
    }

    /** Mit austauschbaren Dateioperationen des Papierkorbs für Fehlerinjektion. */
    AppFixture(Path dataDirectory, Path sourceDirectory, FileTrashStorage.FileOperations trashOperations) {
        this.dataDirectory = dataDirectory;
        this.sourceDirectory = sourceDirectory;
        albums = new FileAlbumRepository(dataDirectory);
        StagingArea staging = new StagingArea(dataDirectory);
        trash = new FileTrashStorage(dataDirectory, albums, clock, RETENTION, trashOperations);
        storage = new FilePhotoStorage(dataDirectory, staging, albums, trash, clock);
        albumService = new AlbumApplicationService(albums, storage, clock);
        photoService = new PhotoApplicationService(albums, storage,
                new FileImageFactsInspector(staging), new Sha256ImageHasher(staging));
    }

    UUID createAlbum(String name) {
        return albumService.createAlbum(name, null).summary().id();
    }

    /** Importiert ein neu erzeugtes PNG mit eindeutigem Inhalt. */
    PhotoView importPhoto(UUID albumId, String title) throws IOException {
        return importPhoto(albumId, title, 60, 40);
    }

    /** Importiert ein neu erzeugtes PNG der angegebenen Mindestgröße mit eindeutigem Inhalt. */
    PhotoView importPhoto(UUID albumId, String title, int width, int height) throws IOException {
        imageNumber++;
        Color color = new Color(imageNumber * 40 % 256, imageNumber * 70 % 256, imageNumber * 110 % 256);
        Path source = TestImages.png(sourceDirectory, "bild-" + imageNumber + ".png", width + imageNumber, height, color);
        return photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(source), title, null));
    }

    Photo photo(UUID albumId, UUID photoId) {
        return albums.findById(albumId).findPhotoById(photoId).orElseThrow();
    }

    long version(UUID albumId) {
        return albums.findById(albumId).version();
    }

    boolean exists(String reference) {
        return Files.exists(dataDirectory.resolve(reference));
    }

    byte[] bytes(String reference) throws IOException {
        return Files.readAllBytes(dataDirectory.resolve(reference));
    }
}
