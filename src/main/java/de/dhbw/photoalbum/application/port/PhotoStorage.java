package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.StagedImage;
import de.dhbw.photoalbum.application.StoredPhoto;
import de.dhbw.photoalbum.application.TrashResult;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.domain.Album;
import de.dhbw.photoalbum.domain.ImportPolicy;
import de.dhbw.photoalbum.domain.Photo;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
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

    /**
     * Hält das Entfernen eines Fotos dauerhaft fest, bevor das Album ohne das Foto gespeichert wird
     * (Journal nach ADR-003). Stürzt die Anwendung vor dem Papierkorb-Commit ab, schließt der
     * Wiederanlauf das Verschieben ab, wenn das Foto nicht mehr im gespeicherten Album steht, und
     * verwirft das Journal sonst. Ein Fehler hier lässt Album und Dateien unverändert.
     */
    void recordPhotoRemoval(UUID albumId, Photo photo);

    /**
     * Legt ein einzelnes Foto nach demselben Copy-before-delete-Vertrag in den Papierkorb.
     * Das Foto wird übergeben, weil es zu diesem Zeitpunkt bereits nicht mehr im gespeicherten
     * Album steht; der Papierkorb braucht seine Metadaten für die Wiederherstellung.
     */
    TrashResult movePhotoToTrash(UUID albumId, Photo photo);

    default PhotoPage loadPage(UUID albumId, int offset, int limit) {
        return loadPage(albumId, offset, limit, SortOrder.NEWEST_FIRST);
    }

    /** @throws ValidationError bei negativem Offset oder einem Limit außerhalb von 0 bis 100 */
    default PhotoPage loadPage(UUID albumId, int offset, int limit, SortOrder order) {
        return loadPage(albumId, new PhotoPageRequest(offset, limit), order);
    }

    /**
     * Liefert Vorschauen für den geprüften Ausschnitt in der angegebenen Sortierung.
     * Bei Limit 0 ist die Seite leer. hasMore gibt an, ob ab dem Offset noch Fotos vorliegen.
     */
    PhotoPage loadPage(UUID albumId, PhotoPageRequest request, SortOrder order);

    /** Liest die appverwaltete Vorschau, die zu diesem Album gehört. */
    byte[] readPreview(UUID albumId, String previewRef);

    default byte[] readPreview(Album album, String previewRef) {
        return readPreview(album.id(), previewRef);
    }
}
