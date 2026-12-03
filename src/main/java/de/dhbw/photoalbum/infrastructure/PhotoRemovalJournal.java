package de.dhbw.photoalbum.infrastructure;

import de.dhbw.photoalbum.infrastructure.AlbumDocument.PhotoDocument;
import java.util.UUID;

/**
 * Inhalt von {@code trash-journal/<photoId>.json} (Schema-Version 1). Wird vor dem Speichern des
 * Albums ohne das Foto atomar geschrieben (ADR-003). Steht das Foto beim Wiederanlauf nicht mehr im
 * Album, schließt der Wiederanlauf das Verschieben in den Papierkorb mit diesen Metadaten ab.
 */
record PhotoRemovalJournal(int schemaVersion, UUID albumId, String removedAt, PhotoDocument photo) {

    static final int CURRENT_SCHEMA_VERSION = 1;
}
