package de.dhbw.photoalbum.infrastructure;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Gespeicherte Form eines Albums in {@code album.json} (Schema-Version 1).
 * Zeitpunkte werden als ISO-8601-Text (UTC) abgelegt. Die Domäne prüft beim Zurückwandeln
 * erneut alle Regeln, sodass eine von Hand veränderte Datei keinen ungültigen Zustand erzeugt.
 */
record AlbumDocument(int schemaVersion, UUID id, String name, String description, long version,
                     String deletedAt, List<PhotoDocument> photos) {

    static final int CURRENT_SCHEMA_VERSION = 1;

    static final class PhotoDocument {
        @JsonProperty private final UUID id;
        @JsonProperty private final String hash;
        @JsonProperty private final String storageRef;
        @JsonProperty private final String previewRef;
        @JsonProperty private final String capturedAt;
        @JsonProperty private final String title;
        @JsonProperty private final String description;
        @JsonProperty private List<String> tags = List.of();
        @JsonProperty private long revision;

        @JsonCreator
        PhotoDocument(@JsonProperty("id") UUID id, @JsonProperty("hash") String hash,
                      @JsonProperty("storageRef") String storageRef,
                      @JsonProperty("previewRef") String previewRef,
                      @JsonProperty("capturedAt") String capturedAt,
                      @JsonProperty("title") String title,
                      @JsonProperty("description") String description) {
            this.id = id;
            this.hash = hash;
            this.storageRef = storageRef;
            this.previewRef = previewRef;
            this.capturedAt = capturedAt;
            this.title = title;
            this.description = description;
        }

        static PhotoDocument from(Photo photo) {
            return from(photo, 0);
        }

        static PhotoDocument from(Photo photo, long revision) {
            PhotoDocument document = new PhotoDocument(photo.id(), photo.hash(), photo.storageRef(), photo.previewRef(),
                    photo.capturedAt().toString(), photo.title(), photo.description());
            document.tags = photo.tags();
            document.revision = revision;
            return document;
        }

        Photo toPhoto() {
            return new Photo(id, hash, storageRef, Instant.parse(capturedAt), title, description, previewRef, tags);
        }

        String storageRef() { return storageRef; }
        String previewRef() { return previewRef; }
        long revision() { return revision; }
    }

    static AlbumDocument from(Album album, List<PhotoDocument> photoDocuments) {
        String deleted = album.deletedAt() == null ? null : album.deletedAt().toString();
        return new AlbumDocument(CURRENT_SCHEMA_VERSION, album.id(), album.name(), album.description(),
                album.version(), deleted, photoDocuments);
    }

    /** Erzeugt die Arbeitskopie; jede Regelverletzung führt zu einer Ausnahme. */
    Album toAlbum(UnaryOperator<PhotoDocument> resolvePhoto) {
        List<Photo> restoredPhotos = new ArrayList<>(photos.size());
        long effectiveVersion = version;
        for (PhotoDocument saved : photos) {
            PhotoDocument current = resolvePhoto.apply(saved);
            if (saved.revision() < 0 || current.revision() < saved.revision()) {
                throw new IllegalStateException("Ungültige Fotorevision");
            }
            effectiveVersion = Math.addExact(effectiveVersion, current.revision() - saved.revision());
            restoredPhotos.add(current.toPhoto());
        }
        Instant deleted = deletedAt == null ? null : Instant.parse(deletedAt);
        return new Album(id, name, description, effectiveVersion, deleted, restoredPhotos);
    }
}
