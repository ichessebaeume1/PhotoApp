package de.dhbw.photoalbum.application.usecase;

import de.dhbw.photoalbum.application.TrashEntry;
import java.util.List;
import java.util.UUID;

/** Anwendungsfälle für Papierkorbeinträge gemäß UC-08. */
public interface ManageTrashUseCase {
    List<TrashEntry> listTrash();

    /** Prüft Frist, Zielalbum, Kapazität und Duplikate vor der Wiederherstellung. */
    void restore(UUID entryId);

    /** Vorschau für die separate Bestätigung einer endgültigen Löschung. */
    TrashEntry requestPermanentDeletion(UUID entryId);

    /** Löscht ausschließlich den bestätigten, appverwalteten Eintrag. */
    void confirmPermanentDeletion(UUID entryId);
}
