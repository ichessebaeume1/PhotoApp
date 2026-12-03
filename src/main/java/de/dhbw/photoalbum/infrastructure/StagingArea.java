package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.ValidationError;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Import-Snapshots unter {@code <datenverzeichnis>/staging/<token>/original}.
 * Prüfung, Hash und Ablage lesen dieselbe Kopie, sodass eine nachträgliche Änderung der
 * Quelldatei den Import nicht beeinflusst. Inspektor, Hasher und Foto-Speicher teilen sich
 * eine Instanz, damit sie denselben Token auflösen.
 */
public final class StagingArea {
    private static final System.Logger LOG = System.getLogger(StagingArea.class.getName());
    private static final String ORIGINAL = "original";
    private static final int BUFFER_SIZE = 64 * 1024;

    private final Path stagingDirectory;

    /** @param dataDirectory Wurzel der App-Daten, dieselbe wie für die übrigen Adapter */
    public StagingArea(Path dataDirectory) {
        this.stagingDirectory = Objects.requireNonNull(dataDirectory, "Datenverzeichnis fehlt").resolve("staging");
    }

    /** Kopiert höchstens maxFileBytes Bytes; bei Fehlern bleibt keine Teilkopie zurück. */
    StagedImage stage(SourceRef source, long maxFileBytes) {
        Path sourceFile = toLocalFile(source);
        if (!Files.isRegularFile(sourceFile)) {
            throw new ValidationError("Die ausgewählte Datei wurde nicht gefunden.");
        }
        UUID token = UUID.randomUUID();
        Path directory = stagingDirectory.resolve(token.toString());
        boolean complete = false;
        try {
            Files.createDirectories(directory);
            copyLimited(sourceFile, directory.resolve(ORIGINAL), maxFileBytes);
            complete = true;
            return new StagedImage(token);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Snapshot fehlgeschlagen: " + sourceFile, e);
            throw new StorageError("Die Datei konnte nicht für den Import gelesen werden.", e);
        } finally {
            if (!complete) {
                deleteRecursively(directory);
            }
        }
    }

    /** @throws StorageError wenn der Snapshot nicht (mehr) vorhanden ist */
    Path resolve(StagedImage staged) {
        Objects.requireNonNull(staged, "Snapshot fehlt");
        Path file = stagingDirectory.resolve(staged.token().toString()).resolve(ORIGINAL);
        if (!Files.isRegularFile(file)) {
            throw new StorageError("Der Import-Snapshot ist nicht mehr vorhanden.");
        }
        return file;
    }

    /** Idempotent; Fehler werden nur protokolliert und beim nächsten Start erneut bereinigt. */
    void discard(StagedImage staged) {
        if (staged != null) {
            deleteRecursively(stagingDirectory.resolve(staged.token().toString()));
        }
    }

    /** Entfernt Snapshot-Reste früherer Läufe (ADR-003). Beim Anwendungsstart aufrufen. */
    public void removeLeftovers() {
        if (!Files.isDirectory(stagingDirectory)) {
            return;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(stagingDirectory)) {
            for (Path entry : entries) {
                deleteRecursively(entry);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Staging-Verzeichnis nicht lesbar: " + stagingDirectory, e);
        }
    }

    private static Path toLocalFile(SourceRef source) {
        if (source == null || !"file".equalsIgnoreCase(source.uri().getScheme())) {
            throw new ValidationError("Es können nur lokale Dateien importiert werden.");
        }
        try {
            return Path.of(source.uri());
        } catch (IllegalArgumentException | FileSystemNotFoundException e) {
            throw new ValidationError("Es können nur lokale Dateien importiert werden.");
        }
    }

    private static void copyLimited(Path source, Path target, long maxFileBytes) throws IOException {
        try (InputStream in = Files.newInputStream(source);
             OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                     StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxFileBytes) {
                    throw new ValidationError("Die Datei überschreitet die erlaubte Dateigröße.");
                }
                out.write(buffer, 0, read);
            }
        }
    }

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
