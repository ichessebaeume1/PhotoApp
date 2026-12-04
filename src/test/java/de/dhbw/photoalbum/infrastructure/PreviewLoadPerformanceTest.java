package de.dhbw.photoalbum.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.domain.SortOrder;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Performance-Messung für NFA-01 / AK-NFA-01.1 unterhalb der Oberfläche.
 * Aufbau nach A-06: 100 Bilder und ihre Vorschauen liegen vor der Messung auf dem Datenträger;
 * die Vorschauerzeugung ist nicht Teil der Messzeit. Gemessen wird vom Öffnen des Cores mit neu
 * erzeugten Adaptern (wie nach einem Neustart) bis zum dekodierten 100. Vorschaubild. Die Zeit für
 * das Zeichnen in Swing fehlt noch; sie kommt mit der Oberfläche (#23) hinzu.
 */
class PreviewLoadPerformanceTest {
    private static final Duration BUDGET = Duration.ofSeconds(2);

    @TempDir
    Path dataDirectory;
    @TempDir
    Path sourceDirectory;

    @Test
    void firstHundredStoredPreviewsAreLoadedWithinTwoSeconds() throws IOException {
        AppFixture setup = new AppFixture(dataDirectory, sourceDirectory);
        UUID albumId = setup.createAlbum("Performance");
        for (int number = 1; number <= 100; number++) {
            setup.importPhoto(albumId, "Foto " + number, 800, 600);
        }

        AppFixture opened = new AppFixture(dataDirectory, sourceDirectory);
        long start = System.nanoTime();
        List<PhotoView> page = opened.photoService.listPhotos(albumId, 0, 100, SortOrder.NEWEST_FIRST).previews();
        long listed = System.nanoTime();
        long readNanos = 0;
        int decoded = 0;
        for (PhotoView view : page) {
            long before = System.nanoTime();
            byte[] bytes = opened.photoService.readPreview(albumId, view.previewRef());
            readNanos += System.nanoTime() - before;
            BufferedImage preview = ImageIO.read(new ByteArrayInputStream(bytes));
            assertNotNull(preview);
            decoded++;
        }
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        System.out.printf("NFA-01 Messung (%s, Java %s): 100 Vorschauen in %d ms"
                        + " (Seite %d ms, Vorschauen lesen %d ms, dekodieren %d ms)%n",
                System.getProperty("os.name"), System.getProperty("java.version"), elapsed.toMillis(),
                (listed - start) / 1_000_000, readNanos / 1_000_000,
                elapsed.toMillis() - (listed - start) / 1_000_000 - readNanos / 1_000_000);
        assertEquals(100, decoded);
        assertTrue(elapsed.compareTo(BUDGET) <= 0, "NFA-01 verletzt: " + elapsed.toMillis() + " ms");
    }
}
