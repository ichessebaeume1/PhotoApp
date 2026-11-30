package de.dhbw.photoalbum.application.port;

import de.dhbw.photoalbum.application.TrashEntry;
import de.dhbw.photoalbum.domain.Photo;
import java.util.List;
import java.util.UUID;

/** Zugriff auf die appverwalteten Papierkorbeinträge für UC-08. */
public interface TrashStorage {
    List<TrashEntry> findAll();

    /** Liest die gespeicherten Fotometadaten eines einzelnen gelöschten Fotos. */
    Photo findPhoto(UUID entryId);

    /**
     * Kopiert die Dateien zur Wiederherstellung. Der Papierkorbeintrag bleibt
     * bis zum erfolgreichen Speichern der aktiven Metadaten vollständig erhalten.
     */
    void copyForRestore(UUID entryId);

    /** Löscht ausschließlich die Papierkorbdaten des Eintrags dauerhaft. */
    void purge(UUID entryId);
}
