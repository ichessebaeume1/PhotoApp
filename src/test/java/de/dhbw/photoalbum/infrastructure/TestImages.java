package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.SourceRef;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Erzeugt kleine, echte Testbilder in einem temporären Verzeichnis. */
final class TestImages {
    private TestImages() {
    }

    static Path png(Path directory, String name, int width, int height, Color color) throws IOException {
        return raster(directory, name, "png", width, height, color, BufferedImage.TYPE_INT_ARGB);
    }

    static Path jpeg(Path directory, String name, int width, int height, Color color) throws IOException {
        return raster(directory, name, "jpg", width, height, color, BufferedImage.TYPE_INT_RGB);
    }

    static Path svg(Path directory, String name) throws IOException {
        Path file = directory.resolve(name);
        Files.writeString(file, """
                <?xml version="1.0" encoding="UTF-8"?>
                <svg xmlns="http://www.w3.org/2000/svg" width="10" height="10">
                  <rect width="10" height="10" fill="teal"/>
                </svg>
                """, StandardCharsets.UTF_8);
        return file;
    }

    static Path text(Path directory, String name, String content) throws IOException {
        Path file = directory.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    static SourceRef source(Path file) {
        return new SourceRef(file.toUri());
    }

    private static Path raster(Path directory, String name, String format, int width, int height,
                               Color color, int type) throws IOException {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(Color.WHITE);
            graphics.drawLine(0, 0, width - 1, height - 1);
        } finally {
            graphics.dispose();
        }
        Path file = directory.resolve(name);
        if (!ImageIO.write(image, format, file.toFile())) {
            throw new IOException("Kein Writer für " + format);
        }
        return file;
    }
}
