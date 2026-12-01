package de.dhbw.photoalbum.application.usecase;

import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.domain.VersionConflict;
import java.util.UUID;

public interface DeleteAlbumUseCase {
    /** Liefert Fotoanzahl und Version für die Bestätigung, ohne zu schreiben. */
    AlbumSummary requestDeletion(UUID albumId);

    /**
     * Speichert den Löschstatus und verschiebt das Album gemäß ADR-003 in den Papierkorb.
     * @throws VersionConflict wenn sich das Album seit der Vorschau geändert hat
     */
    void confirmDeletion(UUID albumId, long expectedVersion);
}
