package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.application.TrashEntry;
import de.dhbw.photoalbum.infrastructure.AlbumDocument.PhotoDocument;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Inhalt von {@code trash/<entryId>/manifest.json} (Schema-Version 1). Das atomare Schreiben dieser
 * Datei ist der Papierkorb-Commit nach ADR-003. Bei einem Album ist {@code photoId} leer und
 * {@code photos} enthält alle Fotos des Albums zum Löschzeitpunkt.
 */
record TrashManifest(int schemaVersion, UUID entryId, UUID albumId, UUID photoId, String title,
                     String deletedAt, String expiresAt, List<PhotoDocument> photos) {

    static final int CURRENT_SCHEMA_VERSION = 1;

    TrashEntry toEntry() {
        return new TrashEntry(entryId, albumId, photoId, title, Instant.parse(deletedAt), Instant.parse(expiresAt));
    }
}
