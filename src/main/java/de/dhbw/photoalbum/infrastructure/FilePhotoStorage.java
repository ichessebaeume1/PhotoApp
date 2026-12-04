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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.batik.transcoder.SVGAbstractTranscoder;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;

/**
 * Legt Originale unverändert unter {@code <daten>/photos/<fotoId>} und Vorschauen als PNG unter
 * {@code <daten>/previews/<fotoId>.png} ab. Referenzen sind relativ zum Datenverzeichnis.
 * SVG-Originale werden unverändert gespeichert und für die Vorschau sicher nach PNG gerendert.
 * Papierkorb-Verschiebungen delegiert der Adapter an {@link FileTrashStorage}.
 */
public final class FilePhotoStorage implements PhotoStorage {
    /** Längste Kante eines Vorschaubilds in Pixeln. */
    static final int PREVIEW_SIZE = 320;
    private static final System.Logger LOG = System.getLogger(FilePhotoStorage.class.getName());

    private final Path dataDirectory;
    private final StagingArea staging;
    private final AlbumRepository albums;
    private final FileTrashStorage trash;
    private final Clock clock;

    public FilePhotoStorage(Path dataDirectory, StagingArea staging, AlbumRepository albums,
                            FileTrashStorage trash, Clock clock) {
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "Datenverzeichnis fehlt").toAbsolutePath().normalize();
        this.staging = Objects.requireNonNull(staging, "StagingArea fehlt");
        this.albums = Objects.requireNonNull(albums, "AlbumRepository fehlt");
        this.trash = Objects.requireNonNull(trash, "FileTrashStorage fehlt");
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
            DataFiles.writeAtomically(original, target -> Files.copy(snapshot, target, StandardCopyOption.REPLACE_EXISTING));
            String format = FileImageFactsInspector.detectFormat(original);
            if (FileImageFactsInspector.JPEG.equals(format) || FileImageFactsInspector.PNG.equals(format)
                    || FileImageFactsInspector.SVG.equals(format)) {
                previewRef = "previews/" + photoId + ".png";
                DataFiles.writeAtomically(dataDirectory.resolve(previewRef), target -> {
                    if (FileImageFactsInspector.SVG.equals(format)) {
                        writeSvgPreview(original, target);
                    } else {
                        writePreview(original, target);
                    }
                });
            }
            complete = true;
            return new StoredPhoto(photoId, storageRef, previewRef, clock.instant());
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Foto konnte nicht abgelegt werden: " + original, e);
            throw new StorageError("Das Foto konnte nicht gespeichert werden.", e);
        } finally {
            if (!complete) {
                DataFiles.deleteQuietly(original);
                if (previewRef != null) {
                    DataFiles.deleteQuietly(dataDirectory.resolve(previewRef));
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
            DataFiles.deleteQuietly(DataFiles.resolveReference(dataDirectory, stored.storageRef()));
            if (stored.previewRef() != null) {
                DataFiles.deleteQuietly(DataFiles.resolveReference(dataDirectory, stored.previewRef()));
            }
        } catch (StorageError e) {
            LOG.log(System.Logger.Level.WARNING, "Ablage nicht bereinigt: " + stored, e);
        }
    }

    @Override
    public TrashResult moveToTrash(UUID albumId) {
        return trash.moveAlbum(albums.findById(albumId));
    }

    @Override
    public void recordPhotoRemoval(UUID albumId, Photo photo) {
        trash.recordPhotoRemoval(albumId, photo);
    }

    @Override
    public TrashResult movePhotoToTrash(UUID albumId, Photo photo) {
        return trash.movePhoto(albumId, photo);
    }

    /** Sortiert über die Domänenregel in einer nicht gespeicherten Arbeitskopie und schneidet die Seite aus. */
    @Override
    public PhotoPage loadPage(UUID albumId, PhotoPageRequest request, SortOrder order) {
        Objects.requireNonNull(request, "Vorschauseite fehlt");
        Album workingCopy = albums.findById(albumId);
        workingCopy.sort(order);
        List<Photo> sorted = workingCopy.photos();
        if (request.tag() != null) {
            sorted = sorted.stream().filter(photo -> photo.hasTag(request.tag())).toList();
        }
        int from = Math.min(request.offset(), sorted.size());
        int to = Math.min(from + request.limit(), sorted.size());
        List<PhotoView> views = sorted.subList(from, to).stream()
                .map(photo -> new PhotoView(
                    photo.id(), photo.title(), photo.description(), photo.previewRef(), photo.tags()
                ))
                .toList();
        return new PhotoPage(views, request.offset(), to < sorted.size(), sorted.size());
    }

    @Override
    public byte[] readPreview(UUID albumId, String previewRef) {
        return readPreview(albums.findById(albumId), previewRef);
    }

    @Override
    public byte[] readPreview(Album album, String previewRef) {
        boolean belongsToAlbum = album.photos().stream()
                .anyMatch(photo -> Objects.equals(previewRef, photo.previewRef()));
        if (!belongsToAlbum) {
            throw new PhotoNotFound("Die Vorschau wurde in diesem Album nicht gefunden.");
        }
        try {
            return Files.readAllBytes(DataFiles.resolveReference(dataDirectory, previewRef));
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Vorschau nicht lesbar: " + previewRef, e);
            throw new StorageError("Die Vorschau konnte nicht geladen werden.", e);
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

    private static void writeSvgPreview(Path original, Path target) throws IOException {
        PNGTranscoder transcoder = new PNGTranscoder();
        transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_MAX_WIDTH, (float) PREVIEW_SIZE);
        transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_MAX_HEIGHT, (float) PREVIEW_SIZE);
        transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_ALLOW_EXTERNAL_RESOURCES, Boolean.FALSE);
        transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_EXECUTE_ONLOAD, Boolean.FALSE);
        transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_ALLOWED_SCRIPT_TYPES, "");
        try (InputStream input = Files.newInputStream(original);
             OutputStream output = Files.newOutputStream(target)) {
            TranscoderInput transcoderInput = new TranscoderInput(input);
            transcoderInput.setXMLReader(FileImageFactsInspector.secureXmlReader());
            transcoder.transcode(transcoderInput, new TranscoderOutput(output));
        } catch (TranscoderException e) {
            throw new IOException("SVG-Vorschau konnte nicht gerendert werden.", e);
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
}
