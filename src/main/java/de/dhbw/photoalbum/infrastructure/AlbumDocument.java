package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.Photo;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Gespeicherte Form eines Albums in {@code album.json} (Schema-Version 1).
 * Zeitpunkte werden als ISO-8601-Text (UTC) abgelegt. Die Domäne prüft beim Zurückwandeln
 * erneut alle Regeln, sodass eine von Hand veränderte Datei keinen ungültigen Zustand erzeugt.
 */
record AlbumDocument(int schemaVersion, UUID id, String name, String description, long version,
                     String deletedAt, List<PhotoDocument> photos) {

    static final int CURRENT_SCHEMA_VERSION = 1;

    record PhotoDocument(UUID id, String hash, String storageRef, String previewRef,
                         String capturedAt, String title, String description) {

        static PhotoDocument from(Photo photo) {
            return new PhotoDocument(photo.id(), photo.hash(), photo.storageRef(), photo.previewRef(),
                    photo.capturedAt().toString(), photo.title(), photo.description());
        }

        Photo toPhoto() {
            return new Photo(id, hash, storageRef, Instant.parse(capturedAt), title, description, previewRef);
        }
    }

    static AlbumDocument from(Album album) {
        List<PhotoDocument> photoDocuments = album.photos().stream().map(PhotoDocument::from).toList();
        String deleted = album.deletedAt() == null ? null : album.deletedAt().toString();
        return new AlbumDocument(CURRENT_SCHEMA_VERSION, album.id(), album.name(), album.description(),
                album.version(), deleted, photoDocuments);
    }

    /** Erzeugt die Arbeitskopie; jede Regelverletzung führt zu einer Ausnahme. */
    Album toAlbum() {
        List<Photo> restoredPhotos = photos.stream().map(PhotoDocument::toPhoto).toList();
        Instant deleted = deletedAt == null ? null : Instant.parse(deletedAt);
        return new Album(id, name, description, version, deleted, restoredPhotos);
    }
}
