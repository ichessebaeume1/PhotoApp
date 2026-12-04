package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.ImageFacts;
import de.dhbw.photoalbum.domain.ImportPolicy;
import de.dhbw.photoalbum.domain.ValidationError;
import java.awt.Color;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Snapshot, Formaterkennung und SHA-256 auf dem echten Dateisystem. */
class ImportSnapshotTest {
    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    private StagingArea staging;
    private FileImageFactsInspector inspector;
    private Sha256ImageHasher hasher;

    @BeforeEach
    void setUp() {
        staging = new StagingArea(dataDirectory);
        inspector = new FileImageFactsInspector(staging);
        hasher = new Sha256ImageHasher(staging);
    }

    @Test
    void snapshotIsAnExactCopyIndependentOfLaterSourceChanges() throws IOException {
        Path source = TestImages.png(sourceDirectory, "bild.png", 40, 30, Color.BLUE);
        byte[] original = Files.readAllBytes(source);

        StagedImage staged = staging.stage(TestImages.source(source), 1_000_000);
        Files.writeString(source, "nachträglich überschrieben");

        assertArrayEquals(original, Files.readAllBytes(staging.resolve(staged)));
    }

    @Test
    void fileAboveTheLimitIsRejectedWithoutLeavingAPartialCopy() throws IOException {
        Path source = TestImages.text(sourceDirectory, "gross.txt", "x".repeat(101));

        assertThrows(ValidationError.class, () -> staging.stage(TestImages.source(source), 100));

        assertEquals(0, entriesIn(dataDirectory.resolve("staging")));
    }

    @Test
    void fileExactlyAtTheLimitIsAccepted() throws IOException {
        Path source = TestImages.text(sourceDirectory, "genau.txt", "x".repeat(100));

        StagedImage staged = staging.stage(TestImages.source(source), 100);

        assertEquals(100, Files.size(staging.resolve(staged)));
    }

    @Test
    void missingOrNonLocalSourcesAreRejected() {
        SourceRef missing = TestImages.source(sourceDirectory.resolve("fehlt.png"));
        SourceRef remote = new SourceRef(URI.create("https://example.org/bild.png"));

        assertThrows(ValidationError.class, () -> staging.stage(missing, 100));
        assertThrows(ValidationError.class, () -> staging.stage(remote, 100));
    }

    @Test
    void discardIsIdempotentAndRemovesTheSnapshot() throws IOException {
        Path source = TestImages.svg(sourceDirectory, "bild.svg");
        StagedImage staged = staging.stage(TestImages.source(source), 1_000_000);

        staging.discard(staged);
        staging.discard(staged);

        assertThrows(StorageError.class, () -> staging.resolve(staged));
        assertThrows(StorageError.class, () -> staging.resolve(new StagedImage(UUID.randomUUID())));
    }

    @Test
    void leftoversFromAnEarlierRunAreRemovedAtStartup() throws IOException {
        Path source = TestImages.svg(sourceDirectory, "bild.svg");
        staging.stage(TestImages.source(source), 1_000_000);
        staging.stage(TestImages.source(source), 1_000_000);

        new StagingArea(dataDirectory).removeLeftovers();

        assertEquals(0, entriesIn(dataDirectory.resolve("staging")));
    }

    @Test
    void formatIsDetectedFromTheContentNotTheFileName() throws IOException {
        Path png = TestImages.png(sourceDirectory, "a.png", 8, 8, Color.RED);
        assertEquals(new ImageFacts(Files.size(png), "PNG"), inspector.inspect(stage(png)));
        StagedImage jpegNamedPng = stage(TestImages.jpeg(sourceDirectory, "falsch.png", 8, 8, Color.RED));
        assertEquals("JPEG", inspector.inspect(jpegNamedPng).detectedFormat());
        assertEquals("SVG", inspector.inspect(stage(TestImages.svg(sourceDirectory, "c.svg"))).detectedFormat());
    }

    /** Review #27: SVG zählt nur als wohlgeformtes XML mit Wurzel svg; DTD-Verweise werden nicht geladen. */
    @Test
    void svgIsOnlyDetectedForWellFormedXmlWithAnSvgRoot() throws IOException {
        Path broken = TestImages.text(sourceDirectory, "kaputt.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"><g></svg>");
        Path truncated = TestImages.text(sourceDirectory, "abgeschnitten.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect");
        Path html = TestImages.text(sourceDirectory, "seite.svg",
                "<html><body><svg xmlns=\"http://www.w3.org/2000/svg\"></svg></body></html>");
        Path withDoctype = TestImages.text(sourceDirectory, "editor.svg", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">
                <svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10"/></svg>
                """);

        assertNull(inspector.inspect(stage(broken)).detectedFormat());
        assertNull(inspector.inspect(stage(truncated)).detectedFormat());
        assertNull(inspector.inspect(stage(html)).detectedFormat());
        assertEquals("SVG", inspector.inspect(stage(withDoctype)).detectedFormat());
    }

    /** SVG mit Entity-Bombe („Billion Laughs“) scheitert an den Parser-Grenzen und gilt nicht als SVG. */
    @Test
    void svgEntityExpansionBombIsNotDetectedAsSvg() throws IOException {
        StringBuilder doctype = new StringBuilder("<!DOCTYPE svg [<!ENTITY l0 \"ha\">");
        for (int level = 1; level <= 10; level++) {
            doctype.append("<!ENTITY l").append(level).append(" \"")
                    .append(("&l" + (level - 1) + ";").repeat(10)).append("\">");
        }
        doctype.append("]>");
        Path bomb = TestImages.text(sourceDirectory, "bombe.svg",
                doctype + "<svg xmlns=\"http://www.w3.org/2000/svg\"><text>&l10;</text></svg>");

        assertNull(inspector.inspect(stage(bomb)).detectedFormat());
    }

    @Test
    void unsupportedOrDisguisedContentHasNoFormatAndIsRejectedByThePolicy() throws IOException {
        StagedImage textAsJpg = stage(TestImages.text(sourceDirectory, "text.jpg", "kein Bild"));
        Path fakePng = sourceDirectory.resolve("kaputt.png");
        Files.write(fakePng, new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3});
        StagedImage brokenPng = stage(fakePng);

        ImageFacts textFacts = inspector.inspect(textAsJpg);
        ImageFacts brokenFacts = inspector.inspect(brokenPng);

        assertNull(textFacts.detectedFormat());
        assertNull(brokenFacts.detectedFormat());
        assertThrows(ValidationError.class, () -> ImportPolicy.DEFAULT.check(textFacts));
        assertThrows(ValidationError.class, () -> ImportPolicy.DEFAULT.check(brokenFacts));
    }

    @Test
    void hashIsTheSha256OfTheSnapshotBytes() throws IOException {
        Path source = sourceDirectory.resolve("abc.bin");
        Files.write(source, "abc".getBytes(StandardCharsets.US_ASCII));

        String hash = hasher.sha256(staging.stage(TestImages.source(source), 100));

        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash);
    }

    @Test
    void identicalContentFromDifferentFilesHasTheSameHash() throws IOException {
        Path first = TestImages.png(sourceDirectory, "eins.png", 16, 16, Color.GREEN);
        Path copy = Files.copy(first, sourceDirectory.resolve("kopie-mit-anderem-namen.png"));

        assertEquals(hasher.sha256(stage(first)), hasher.sha256(stage(copy)));
        assertFalse(hasher.sha256(stage(first)).isBlank());
    }

    private StagedImage stage(Path file) {
        return staging.stage(TestImages.source(file), 1_000_000);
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
