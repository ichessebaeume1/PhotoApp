package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.port.AlbumRepository;
import de.dhbw.photoalbum.application.port.PhotoStorage;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Legt Originale unverändert unter {@code <daten>/photos/<fotoId>} und Vorschauen als PNG unter
 * {@code <daten>/previews/<fotoId>.png} ab. Referenzen sind relativ zum Datenverzeichnis.
 * Für SVG wird keine Vorschau erzeugt, weil Java SVG nicht ohne Zusatzbibliothek rendern kann.
 * Der Papierkorb (moveToTrash, movePhotoToTrash) folgt in einem eigenen Schritt von #22.
 */
public final class FilePhotoStorage implements PhotoStorage {
    /** Längste Kante eines Vorschaubilds in Pixeln. */
    static final int PREVIEW_SIZE = 320;
    private static final System.Logger LOG = System.getLogger(FilePhotoStorage.class.getName());

    private final Path dataDirectory;
    private final StagingArea staging;
    private final AlbumRepository albums;
    private final Clock clock;

    public FilePhotoStorage(Path dataDirectory, StagingArea staging, AlbumRepository albums, Clock clock) {
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "Datenverzeichnis fehlt").toAbsolutePath().normalize();
        this.staging = Objects.requireNonNull(staging, "StagingArea fehlt");
        this.albums = Objects.requireNonNull(albums, "AlbumRepository fehlt");
        this.clock = Objects.requireNonNull(clock, "Clock fehlt");
    }

    @Override
    public StagedImage stage(SourceRef source, long maxFileBytes) {
        return staging.stage(source, maxFileBytes);
    }

    /** Das Aufnahmedatum ist der Importzeitpunkt (A-05, AK-05.3: zuletzt importierte Fotos zuerst). */
    @Override
    public StoredPhoto store(StagedImage staged) {
        Path snapshot = staging.resolve(staged);
        UUID photoId = UUID.randomUUID();
        String storageRef = "photos/" + photoId;
        Path original = dataDirectory.resolve(storageRef);
        String previewRef = null;
        boolean complete = false;
        try {
            writeAtomically(original, target -> Files.copy(snapshot, target, StandardCopyOption.REPLACE_EXISTING));
            String format = FileImageFactsInspector.detectFormat(original);
            if (FileImageFactsInspector.JPEG.equals(format) || FileImageFactsInspector.PNG.equals(format)) {
                previewRef = "previews/" + photoId + ".png";
                writeAtomically(dataDirectory.resolve(previewRef), target -> writePreview(original, target));
            }
            complete = true;
            return new StoredPhoto(photoId, storageRef, previewRef, clock.instant());
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Foto konnte nicht abgelegt werden: " + original, e);
            throw new StorageError("Das Foto konnte nicht gespeichert werden.", e);
        } finally {
            if (!complete) {
                deleteQuietly(original);
                if (previewRef != null) {
                    deleteQuietly(dataDirectory.resolve(previewRef));
                }
            }
        }
    }

    @Override
    public void discardStage(StagedImage staged) {
        staging.discard(staged);
    }

    /** Fehler werden protokolliert; die Wiederaufnahme mit Journal folgt mit dem Papierkorb (ADR-003). */
    @Override
    public void removeStored(StoredPhoto stored) {
        if (stored == null) {
            return;
        }
        try {
            deleteQuietly(resolveReference(stored.storageRef()));
            if (stored.previewRef() != null) {
                deleteQuietly(resolveReference(stored.previewRef()));
            }
        } catch (StorageError e) {
            LOG.log(System.Logger.Level.WARNING, "Ablage nicht bereinigt: " + stored, e);
        }
    }

    @Override
    public TrashResult moveToTrash(UUID albumId) {
        throw trashNotAvailable();
    }

    @Override
    public TrashResult movePhotoToTrash(UUID albumId, UUID photoId) {
        throw trashNotAvailable();
    }

    /** Sortiert über die Domänenregel in einer nicht gespeicherten Arbeitskopie und schneidet die Seite aus. */
    @Override
    public PhotoPage loadPage(UUID albumId, PhotoPageRequest request, SortOrder order) {
        Objects.requireNonNull(request, "Vorschauseite fehlt");
        Album workingCopy = albums.findById(albumId);
        workingCopy.sort(order);
        List<Photo> sorted = workingCopy.photos();
        int from = Math.min(request.offset(), sorted.size());
        int to = Math.min(from + request.limit(), sorted.size());
        List<PhotoView> views = sorted.subList(from, to).stream()
                .map(photo -> new PhotoView(photo.id(), photo.title(), photo.previewRef()))
                .toList();
        return new PhotoPage(views, request.offset(), to < sorted.size());
    }

    @Override
    public byte[] readPreview(UUID albumId, String previewRef) {
        boolean belongsToAlbum = albums.findById(albumId).photos().stream()
                .anyMatch(photo -> Objects.equals(previewRef, photo.previewRef()));
        if (!belongsToAlbum) {
            throw new PhotoNotFound("Die Vorschau wurde in diesem Album nicht gefunden.");
        }
        try {
            return Files.readAllBytes(resolveReference(previewRef));
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Vorschau nicht lesbar: " + previewRef, e);
            throw new StorageError("Die Vorschau konnte nicht geladen werden.", e);
        }
    }

    /** Löst eine gespeicherte Referenz auf und verhindert Pfade außerhalb des Datenverzeichnisses. */
    private Path resolveReference(String reference) {
        Path resolved = dataDirectory.resolve(reference).normalize();
        if (!resolved.startsWith(dataDirectory) || resolved.equals(dataDirectory)) {
            throw new StorageError("Ungültige Dateireferenz.");
        }
        return resolved;
    }

    private static StorageError trashNotAvailable() {
        return new StorageError("Der Papierkorb ist noch nicht verfügbar. Es wurde nichts gelöscht.");
    }

    @FunctionalInterface
    private interface ContentWriter {
        void writeTo(Path target) throws IOException;
    }

    /** Schreibt in eine temporäre Datei, flusht und benennt atomar um: nie eine halbe Datei am Ziel. */
    private static void writeAtomically(Path target, ContentWriter writer) throws IOException {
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

    /** Liest das Bild verkleinert (Subsampling), damit große Fotos nicht vollständig in den Speicher müssen. */
    private static void writePreview(Path original, Path target) throws IOException {
        BufferedImage source = readSubsampled(original);
        double scale = Math.min(1.0, (double) PREVIEW_SIZE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage preview = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = preview.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        if (!ImageIO.write(preview, "png", target.toFile())) {
            throw new IOException("Kein PNG-Writer verfügbar");
        }
    }

    private static BufferedImage readSubsampled(Path file) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw new IOException("Kein passender Bildleser");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int longestSide = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, longestSide / (PREVIEW_SIZE * 2));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Datei bleibt verwaist zurück: " + file, e);
        }
    }
}
