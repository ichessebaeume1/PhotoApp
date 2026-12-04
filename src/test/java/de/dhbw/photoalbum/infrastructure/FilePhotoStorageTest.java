package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ablage, Vorschauen und Seitenabruf auf dem echten Dateisystem. */
class FilePhotoStorageTest {
    private static final Instant NOW = Instant.parse("2026-12-03T09:00:00Z");

    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    private StagingArea staging;
    private FileAlbumRepository albums;
    private FilePhotoStorage storage;

    @BeforeEach
    void setUp() {
        staging = new StagingArea(dataDirectory);
        albums = new FileAlbumRepository(dataDirectory);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        FileTrashStorage trash = new FileTrashStorage(dataDirectory, albums, clock, Duration.ofDays(30));
        storage = new FilePhotoStorage(dataDirectory, staging, albums, trash, clock);
    }

    @Test
    void storedOriginalIsByteIdenticalAndGetsASmallPreview() throws IOException {
        Path source = TestImages.png(sourceDirectory, "gross.png", 1600, 1200, Color.ORANGE);

        StoredPhoto stored = storage.store(stage(source));

        assertArrayEquals(Files.readAllBytes(source), Files.readAllBytes(dataDirectory.resolve(stored.storageRef())));
        BufferedImage preview = ImageIO.read(dataDirectory.resolve(stored.previewRef()).toFile());
        assertNotNull(preview);
        assertEquals(FilePhotoStorage.PREVIEW_SIZE, preview.getWidth());
        assertEquals(240, preview.getHeight());
        assertEquals(NOW, stored.capturedAt());
    }

    @Test
    void smallJpegKeepsItsSizeInThePreview() throws IOException {
        StoredPhoto stored = storage.store(stage(TestImages.jpeg(sourceDirectory, "klein.jpg", 50, 20, Color.RED)));

        BufferedImage preview = ImageIO.read(dataDirectory.resolve(stored.previewRef()).toFile());

        assertEquals(50, preview.getWidth());
        assertEquals(20, preview.getHeight());
    }

    @Test
    void svgIsStoredUnchangedAndGetsABoundedPreview() throws IOException {
        Path source = TestImages.svg(sourceDirectory, "grafik.svg");

        StoredPhoto stored = storage.store(stage(source));

        assertNotNull(stored.previewRef());
        assertArrayEquals(Files.readAllBytes(source), Files.readAllBytes(dataDirectory.resolve(stored.storageRef())));
        BufferedImage preview = ImageIO.read(dataDirectory.resolve(stored.previewRef()).toFile());
        assertNotNull(preview);
        assertTrue(preview.getWidth() <= FilePhotoStorage.PREVIEW_SIZE);
        assertTrue(preview.getHeight() <= FilePhotoStorage.PREVIEW_SIZE);
    }

    @Test
    void unreadableImageDataFailsWithoutLeavingStoredFiles() throws IOException {
        Path valid = TestImages.png(sourceDirectory, "voll.png", 200, 200, Color.CYAN);
        Path truncated = sourceDirectory.resolve("abgeschnitten.png");
        Files.write(truncated, Arrays.copyOf(Files.readAllBytes(valid), 60));

        assertThrows(StorageError.class, () -> storage.store(stage(truncated)));

        assertEquals(List.of(), filesIn(dataDirectory.resolve("photos")));
        assertEquals(List.of(), filesIn(dataDirectory.resolve("previews")));
    }

    @Test
    void removeStoredDeletesOriginalAndPreviewAndIsSafeToRepeat() throws IOException {
        StoredPhoto stored = storage.store(stage(TestImages.png(sourceDirectory, "weg.png", 30, 30, Color.BLACK)));

        storage.removeStored(stored);
        storage.removeStored(stored);

        assertFalse(Files.exists(dataDirectory.resolve(stored.storageRef())));
        assertFalse(Files.exists(dataDirectory.resolve(stored.previewRef())));
    }

    @Test
    void pagesFollowTheNewestFirstOrderAndReportFurtherPhotos() {
        Album album = albumWithPhotos(150);

        PhotoPage first = storage.loadPage(album.id(), new PhotoPageRequest(0, 100), SortOrder.NEWEST_FIRST);
        PhotoPage second = storage.loadPage(album.id(), new PhotoPageRequest(100, 50), SortOrder.NEWEST_FIRST);

        assertEquals(100, first.previews().size());
        assertTrue(first.hasMore());
        assertEquals("Foto 150", first.previews().get(0).title());
        assertEquals(50, second.previews().size());
        assertFalse(second.hasMore());
        assertEquals("Foto 001", second.previews().get(49).title());
    }

    @Test
    void pagesIncludePhotoDescriptionsForTheUi() {
        Photo photo = new Photo(new UUID(0, 1), "1".repeat(64), "photos/1",
                NOW, "Mit Beschreibung", "Ein schöner Tag");
        Album album = new Album(UUID.randomUUID(), "Album", null, 0, null, List.of(photo));
        albums.save(album);

        PhotoView view = storage.loadPage(album.id(),
                new PhotoPageRequest(0, 10), SortOrder.NEWEST_FIRST).previews().get(0);

        assertEquals("Ein schöner Tag", view.description());
    }

    @Test
    void alphabeticalOrderUsesTheTitle() {
        Album album = albumWithPhotos(3);

        List<String> titles = storage.loadPage(album.id(), new PhotoPageRequest(0, 10), SortOrder.ALPHABETICAL)
                .previews().stream().map(PhotoView::title).toList();

        assertEquals(List.of("Foto 001", "Foto 002", "Foto 003"), titles);
    }

    @Test
    void emptyAndOutOfRangePagesHaveNoPreviews() {
        Album album = albumWithPhotos(3);

        PhotoPage empty = storage.loadPage(album.id(), new PhotoPageRequest(1, 0), SortOrder.NEWEST_FIRST);
        PhotoPage beyond = storage.loadPage(album.id(), new PhotoPageRequest(10, 5), SortOrder.NEWEST_FIRST);

        assertEquals(List.of(), empty.previews());
        assertTrue(empty.hasMore());
        assertEquals(List.of(), beyond.previews());
        assertFalse(beyond.hasMore());
    }

    @Test
    void previewIsOnlyReadableThroughItsOwnAlbum() throws IOException {
        StoredPhoto stored = storage.store(stage(TestImages.png(sourceDirectory, "v.png", 40, 40, Color.MAGENTA)));
        Album owner = new Album(UUID.randomUUID(), "Besitzer");
        owner.addPhoto(stored.toPhoto("a".repeat(64), "Mit Vorschau"));
        albums.save(owner);
        Album other = new Album(UUID.randomUUID(), "Fremd");
        albums.save(other);

        byte[] preview = storage.readPreview(owner.id(), stored.previewRef());

        assertNotNull(ImageIO.read(new ByteArrayInputStream(preview)));
        assertThrows(PhotoNotFound.class, () -> storage.readPreview(other.id(), stored.previewRef()));
        assertThrows(PhotoNotFound.class, () -> storage.readPreview(owner.id(), "../album.json"));
    }

    private StagedImage stage(Path file) {
        return storage.stage(TestImages.source(file), 1_000_000);
    }

    /** Foto n wurde n Minuten nach dem Start importiert und heißt „Foto nnn“. */
    /** AK-05.2: Ein aktives Album ohne Fotos liefert eine leere erste Seite ohne Fehler. */
    @Test
    void emptyAlbumOpensWithAnEmptyFirstPage() {
        Album album = albumWithPhotos(0);

        PhotoPage first = storage.loadPage(album.id(), new PhotoPageRequest(0, 100), SortOrder.NEWEST_FIRST);

        assertEquals(List.of(), first.previews());
        assertFalse(first.hasMore());
        assertEquals(0, albums.findById(album.id()).photoCount());
    }

    private Album albumWithPhotos(int count) {
        List<Photo> photos = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            photos.add(new Photo(new UUID(0, number), String.format("%064x", number), "photos/" + number,
                    NOW.plusSeconds(60L * number), String.format("Foto %03d", number)));
        }
        Album album = new Album(UUID.randomUUID(), "Viele Fotos", null, 0, null, photos);
        albums.save(album);
        return album;
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.toList();
        }
    }
}
