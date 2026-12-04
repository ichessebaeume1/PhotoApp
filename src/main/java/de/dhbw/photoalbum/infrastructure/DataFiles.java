package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.error.StorageError;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.stream.Stream;

/** Gemeinsame Dateioperationen der Adapter im Datenverzeichnis. */
final class DataFiles {
    private static final System.Logger LOG = System.getLogger(DataFiles.class.getName());

    private DataFiles() {
    }

    @FunctionalInterface
    interface ContentWriter {
        void writeTo(Path target) throws IOException;
    }

    /** Schreibt in eine temporäre Datei, flusht und benennt atomar um: nie eine halbe Datei am Ziel. */
    static void writeAtomically(Path target, ContentWriter writer) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName() + "-", ".tmp");
        try {
            writer.writeTo(temporary);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Löst eine gespeicherte Referenz auf und verhindert Pfade außerhalb des Datenverzeichnisses. */
    static Path resolveReference(Path dataDirectory, String reference) {
        Path resolved = dataDirectory.resolve(reference).normalize();
        if (!resolved.startsWith(dataDirectory) || resolved.equals(dataDirectory)) {
            throw new StorageError("Ungültige Dateireferenz.");
        }
        return resolved;
    }

    /** Löscht eine Datei; ein Fehler wird nur protokolliert. */
    static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Datei bleibt verwaist zurück: " + file, e);
        }
    }

    /** Löscht ein Verzeichnis samt Inhalt; Fehler werden nur protokolliert. */
    static void deleteRecursively(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> entries = Files.walk(path)) {
            for (Path entry : entries.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Konnte nicht bereinigt werden: " + path, e);
        }
    }
}
