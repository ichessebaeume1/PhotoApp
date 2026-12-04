package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.ValidationError;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Security-Tests für Dateieingaben: manipulierte Referenzen in gespeicherten Daten, getarnte und
 * aktive Inhalte sowie ungeeignete Quellen. Erwartung jeweils: Ablehnung ohne Zugriff außerhalb des
 * Datenverzeichnisses und ohne Dateireste.
 */
class FileInputSecurityTest {
    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;
    @TempDir
    Path outsideDirectory;

    private AppFixture app;
    private Path outsideFile;
    private byte[] outsideContent;

    @BeforeEach
    void setUp() throws IOException {
        app = new AppFixture(dataDirectory, sourceDirectory);
        outsideFile = outsideDirectory.resolve("privat.txt");
        outsideContent = "Datei außerhalb des Datenverzeichnisses".getBytes(StandardCharsets.UTF_8);
        Files.write(outsideFile, outsideContent);
    }

    /** Pfad-Traversal über eine manipulierte album.json: Löschen darf keine fremde Datei verschieben. */
    @Test
    void manipulatedStorageReferenceCannotMoveFilesOutsideTheDataDirectory() throws IOException {
        UUID albumId = albumWithPhotoReferences(relativeOutsideReference(), null);

        assertThrows(StorageError.class, () -> app.albumService.confirmDeletion(albumId, 0));

        assertArrayEquals(outsideContent, Files.readAllBytes(outsideFile));
        assertNull(app.albums.findById(albumId).deletedAt(), "Album wird zurückgesetzt");
        assertEquals(List.of(), app.trash.findAll());
    }

    /** Pfad-Traversal über eine manipulierte Vorschaureferenz: kein Lesen außerhalb des Datenverzeichnisses. */
    @Test
    void manipulatedPreviewReferenceCannotReadOutsideFiles() {
        UUID albumId = albumWithPhotoReferences("photos/" + UUID.randomUUID(), relativeOutsideReference());

        assertThrows(StorageError.class, () -> app.photoService.readPreview(albumId, relativeOutsideReference()));
        assertThrows(PhotoNotFound.class, () -> app.photoService.readPreview(albumId, outsideFile.toString()));
    }

    /** Getarnte ausführbare Datei mit Bildendung wird am Inhalt erkannt und abgelehnt. */
    @Test
    void executableDisguisedAsImageIsRejectedWithoutLeftovers() throws IOException {
        UUID albumId = app.createAlbum("Album");
        Path disguised = sourceDirectory.resolve("urlaub.jpg");
        Files.write(disguised, new byte[] {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0});

        assertThrows(ValidationError.class, () -> app.photoService.addPhoto(
                new AddPhotoCommand(albumId, TestImages.source(disguised), "Getarnt", null)));

        assertEquals(0, app.albums.findById(albumId).photoCount());
        assertEquals(0, entriesIn(dataDirectory.resolve("photos")));
        assertEquals(0, entriesIn(dataDirectory.resolve("staging")));
    }

    /**
     * SVG mit Skript und onload-Handler: Das Original bleibt unverändert, die Vorschau wird ohne
     * Ausführung des Skripts gerendert. Würde das Skript laufen, wäre die Fläche rot statt blau.
     */
    @Test
    void svgWithScriptIsStoredUnchangedAndRenderedWithoutRunningTheScript() throws IOException {
        UUID albumId = app.createAlbum("Album");
        Path svg = sourceDirectory.resolve("aktiv.svg");
        Files.writeString(svg, """
                <svg xmlns="http://www.w3.org/2000/svg" width="40" height="40"
                     onload="document.getElementById('flaeche').setAttribute('fill', 'red')">
                  <rect id="flaeche" width="40" height="40" fill="blue"/>
                  <script type="text/ecmascript">
                    document.getElementById('flaeche').setAttribute('fill', 'red');
                  </script>
                </svg>
                """, StandardCharsets.UTF_8);

        PhotoView view = app.photoService.addPhoto(new AddPhotoCommand(albumId, TestImages.source(svg), "Aktiv", null));

        Photo stored = app.photo(albumId, view.id());
        assertArrayEquals(Files.readAllBytes(svg), app.bytes(stored.storageRef()));
        BufferedImage preview = ImageIO.read(new ByteArrayInputStream(app.bytes(view.previewRef())));
        assertEquals(0x0000FF, preview.getRGB(preview.getWidth() / 2, preview.getHeight() / 2) & 0xFFFFFF,
                "Vorschau zeigt den Zustand ohne Skript");
    }

    /** Verzeichnisse und Nicht-Datei-Quellen werden vor jedem Kopieren abgelehnt. */
    @Test
    void unsuitableSourcesAreRejectedBeforeCopying() throws IOException {
        UUID albumId = app.createAlbum("Album");
        List<SourceRef> sources = List.of(
                TestImages.source(sourceDirectory),
                new SourceRef(URI.create("https://example.org/bild.png")),
                new SourceRef(URI.create("jar:file:/tmp/archiv.jar!/bild.png")));

        for (SourceRef source : sources) {
            assertThrows(ValidationError.class,
                    () -> app.photoService.addPhoto(new AddPhotoCommand(albumId, source, "Quelle", null)),
                    source.uri().toString());
        }
        assertEquals(0, entriesIn(dataDirectory.resolve("staging")));
    }

    private UUID albumWithPhotoReferences(String storageRef, String previewRef) {
        UUID albumId = UUID.randomUUID();
        Photo photo = new Photo(UUID.randomUUID(), "f".repeat(64), storageRef, AppFixture.NOW, "Manipuliert", null,
                previewRef);
        app.albums.save(new Album(albumId, "Manipuliert", null, 0, null, List.of(photo)));
        return albumId;
    }

    private String relativeOutsideReference() {
        return dataDirectory.toAbsolutePath().normalize().relativize(outsideFile.toAbsolutePath().normalize()).toString();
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
