package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ImportPolicy;
import java.util.UUID;

/** Fehler des Speichers werden als {@link StorageError} gemeldet. */
public interface PhotoStorage {
    default StagedImage stage(SourceRef source) {
        return stage(source, ImportPolicy.DEFAULT.maxFileBytes());
    }

    /**
     * Erstellt einen unveränderlichen Snapshot mit höchstens maxFileBytes Bytes.
     * Bei einem Fehler räumt der Adapter eigene Teilkopien auf.
     */
    StagedImage stage(SourceRef source, long maxFileBytes);

    /** Legt genau den Snapshot unter einer neuen ID ab. Fehler hinterlassen keine fertige Ablage. */
    StoredPhoto store(StagedImage staged);

    /** Gibt den Snapshot idempotent frei und erfasst Bereinigungsfehler für die Wiederaufnahme. */
    void discardStage(StagedImage staged);

    /** Bereinigt eine noch nicht referenzierte Importdatei und erfasst Fehler für die Wiederaufnahme. */
    void removeStored(StoredPhoto stored);

    /**
     * Kopiert und prüft alle Dateien vor dem Papierkorb-Commit gemäß ADR-003.
     * Vor dem Commit bleiben Originale vollständig. Danach ist nur noch Bereinigung offen.
     */
    TrashResult moveToTrash(UUID albumId);

    /** Legt ein einzelnes Foto nach demselben Copy-before-delete-Vertrag in den Papierkorb. */
    TrashResult movePhotoToTrash(UUID albumId, UUID photoId);

    default PhotoPage loadPage(UUID albumId, int offset, int limit) {
        return loadPage(albumId, offset, limit, SortOrder.NEWEST_FIRST);
    }

    /** Liefert bis zu 100 Vorschauen in der angegebenen Sortierung. */
    PhotoPage loadPage(UUID albumId, int offset, int limit, SortOrder order);

    /** Liest die appverwaltete Vorschau, die zu diesem Album gehört. */
    byte[] readPreview(UUID albumId, String previewRef);
}
