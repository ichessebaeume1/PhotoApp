package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.service.PhotoApplicationService;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Abnahmeszenario 2 (TESTING.md): Fotoimport über den Anwendungsservice mit allen echten
 * Dateisystem-Adaptern. Prüft Formate, unveränderte Originale (NFA-04), Duplikate und Neustart.
 */
class PhotoImportAcceptanceTest {
    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    private UUID albumId;

    @BeforeEach
    void createAlbum() {
        albumId = UUID.randomUUID();
        new FileAlbumRepository(dataDirectory).save(new Album(albumId, "Urlaub"));
    }

    @Test
    void supportedFormatsAreImportedUnchangedAndSurviveARestart() throws IOException {
        Map<String, Path> sources = Map.of(
                "Strand", TestImages.png(sourceDirectory, "strand.png", 640, 480, Color.YELLOW),
                "Berg", TestImages.jpeg(sourceDirectory, "berg.jpg", 300, 200, Color.GREEN),
                "See", TestImages.jpeg(sourceDirectory, "see.jpeg", 200, 300, Color.BLUE),
                "Logo", TestImages.svg(sourceDirectory, "logo.svg"));
        PhotoApplicationService firstRun = service();
        for (Map.Entry<String, Path> source : sources.entrySet()) {
            firstRun.addPhoto(new AddPhotoCommand(albumId, TestImages.source(source.getValue()), source.getKey(), null));
        }

        PhotoApplicationService afterRestart = service();
        List<PhotoView> views = afterRestart.listPhotos(albumId, 0, 100, SortOrder.ALPHABETICAL).previews();

        assertEquals(List.of("Berg", "Logo", "See", "Strand"), views.stream().map(PhotoView::title).toList());
        Map<String, Photo> stored = new FileAlbumRepository(dataDirectory).findById(albumId).photos().stream()
                .collect(Collectors.toMap(Photo::title, photo -> photo));
        for (Map.Entry<String, Path> source : sources.entrySet()) {
            Path original = dataDirectory.resolve(stored.get(source.getKey()).storageRef());
            assertArrayEquals(Files.readAllBytes(source.getValue()), Files.readAllBytes(original), source.getKey());
        }
        PhotoView strand = views.get(3);
        assertTrue(afterRestart.readPreview(albumId, strand.previewRef()).length > 0);
        assertEquals(List.of(), filesIn(dataDirectory.resolve("staging")));
    }

    @Test
    void duplicateContentIsRejectedAndLeavesAlbumAndFilesUnchanged() throws IOException {
        Path source = TestImages.png(sourceDirectory, "foto.png", 64, 64, Color.RED);
        Path sameContent = Files.copy(source, sourceDirectory.resolve("kopie.png"));
        PhotoApplicationService service = service();
        service.addPhoto(new AddPhotoCommand(albumId, TestImages.source(source), "Original", null));
        long versionBefore = new FileAlbumRepository(dataDirectory).findById(albumId).version();
        List<Path> photosBefore = filesIn(dataDirectory.resolve("photos"));

        assertThrows(DuplicatePhoto.class, () -> service.addPhoto(
                new AddPhotoCommand(albumId, TestImages.source(sameContent), "Kopie", null)));

        Album album = new FileAlbumRepository(dataDirectory).findById(albumId);
        assertEquals(versionBefore, album.version());
        assertEquals(1, album.photoCount());
        assertEquals(photosBefore, filesIn(dataDirectory.resolve("photos")));
        assertEquals(List.of(), filesIn(dataDirectory.resolve("staging")));
    }

    @Test
    void unsupportedFileIsRejectedWithoutAnyStoredFile() throws IOException {
        Path textFile = TestImages.text(sourceDirectory, "notizen.png", "Das ist kein Bild.");

        assertThrows(ValidationError.class, () -> service().addPhoto(
                new AddPhotoCommand(albumId, TestImages.source(textFile), "Notizen", null)));

        assertEquals(0, new FileAlbumRepository(dataDirectory).findById(albumId).photoCount());
        assertEquals(List.of(), filesIn(dataDirectory.resolve("photos")));
        assertEquals(List.of(), filesIn(dataDirectory.resolve("staging")));
    }

    /** AK-01.10, Review #27: Eine beschädigte SVG ohne gültiges XML wird ohne Dateireste abgelehnt. */
    @Test
    void brokenSvgIsRejectedWithoutAnyStoredFile() throws IOException {
        Path brokenSvg = TestImages.text(sourceDirectory, "kaputt.svg",
                "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"><rect width=\"10\"></svg>");

        assertThrows(ValidationError.class, () -> service().addPhoto(
                new AddPhotoCommand(albumId, TestImages.source(brokenSvg), "Kaputt", null)));

        assertEquals(0, new FileAlbumRepository(dataDirectory).findById(albumId).photoCount());
        assertEquals(List.of(), filesIn(dataDirectory.resolve("photos")));
        assertEquals(List.of(), filesIn(dataDirectory.resolve("staging")));
    }

    /** Baut die Adapter wie beim Anwendungsstart neu auf. */
    private PhotoApplicationService service() {
        FileAlbumRepository albums = new FileAlbumRepository(dataDirectory);
        StagingArea staging = new StagingArea(dataDirectory);
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T09:00:00Z"), ZoneOffset.UTC);
        FileTrashStorage trash = new FileTrashStorage(dataDirectory, albums, clock, Duration.ofDays(30));
        return new PhotoApplicationService(albums, new FilePhotoStorage(dataDirectory, staging, albums, trash, clock),
                new FileImageFactsInspector(staging), new Sha256ImageHasher(staging));
    }

    private static List<Path> filesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.sorted().toList();
        }
    }
}
