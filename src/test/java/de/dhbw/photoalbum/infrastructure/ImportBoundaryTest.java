package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.domain.ImportPolicy;
import de.dhbw.photoalbum.domain.ValidationError;
import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Grenzwertanalyse und Äquivalenzklassen für den Fotoimport mit allen echten Adaptern
 * (AK-01.7, AK-01.8, AK-01.12, AK-01.13). 50 MB = 50.000.000 Byte (A-01).
 */
class ImportBoundaryTest {
    private static final long LIMIT = ImportPolicy.DEFAULT.maxFileBytes();

    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    /** AK-01.7: genau 50.000.000 Byte werden importiert und byte-gleich gespeichert. */
    @Test
    void photoOfExactlyFiftyMegabytesIsImported() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Path source = pngPaddedTo(LIMIT, "genau.png");

        PhotoView view = app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(source), "Genau", null));

        assertEquals(LIMIT, Files.size(dataDirectory.resolve(app.photo(albumId, view.id()).storageRef())));
    }

    /** AK-01.8: ein Byte über der Grenze wird abgelehnt; es entsteht keine Memory und keine Datei. */
    @Test
    void photoOneByteAboveTheLimitIsRejected() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Path source = pngPaddedTo(LIMIT + 1, "zu-gross.png");

        ValidationError error = assertThrows(ValidationError.class, () -> app.photoService.addPhoto(
                new AddPhotoCommand(albumId, TestImages.source(source), "Zu groß", null)));

        assertEquals("Die Datei überschreitet die erlaubte Dateigröße.", error.getMessage());
        assertEquals(0, app.albums.findById(albumId).photoCount());
        assertEquals(0, app.version(albumId));
        assertEquals(false, Files.isDirectory(dataDirectory.resolve("photos")));
    }

    /** AK-01.12 (A-07): Großgeschriebene Endungen sind gültig; entscheidend ist der Inhalt. */
    @Test
    void upperCaseExtensionsAreImported() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Path jpg = TestImages.jpeg(sourceDirectory, "FOTO.JPG", 30, 20, Color.PINK);
        Path png = TestImages.png(sourceDirectory, "BILD.PNG", 30, 20, Color.ORANGE);

        app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(jpg), "Jpg", null));
        app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(png), "Png", null));

        assertEquals(2, app.albums.findById(albumId).photoCount());
    }

    /** AK-01.13: gleicher Dateiname, anderer Inhalt: beide Fotos bleiben getrennt erhalten. */
    @Test
    void sameFileNameWithDifferentContentKeepsBothPhotos() throws IOException {
        AppFixture app = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = app.createAlbum("Album");
        Path first = TestImages.png(Files.createDirectory(sourceDirectory.resolve("a")), "bild.png", 20, 20, Color.RED);
        Path second = TestImages.png(Files.createDirectory(sourceDirectory.resolve("b")), "bild.png", 20, 20, Color.BLUE);

        PhotoView one = app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(first), "Rot", null));
        PhotoView two = app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(second), "Blau", null));

        assertArrayEquals(Files.readAllBytes(first), app.bytes(app.photo(albumId, one.id()).storageRef()));
        assertArrayEquals(Files.readAllBytes(second), app.bytes(app.photo(albumId, two.id()).storageRef()));
    }

    /** Ein gültiges PNG, mit Nullbytes nach dem Bildende auf die gewünschte Dateigröße aufgefüllt. */
    private Path pngPaddedTo(long size, String name) throws IOException {
        Path file = TestImages.png(sourceDirectory, name, 50, 50, Color.GREEN);
        long padding = size - Files.size(file);
        try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.APPEND)) {
            byte[] zeros = new byte[1 << 20];
            while (padding > 0) {
                int chunk = (int) Math.min(zeros.length, padding);
                out.write(zeros, 0, chunk);
                padding -= chunk;
            }
        }
        assertEquals(size, Files.size(file));
        return file;
    }
}
