# Issue #22 – Lokale Datenhaltung, Teil 3: Papierkorb und Wiederanlauf

## Arbeitsauftrag

Nach Teil 1 (Alben) und Teil 2 (Fotoimport) den Papierkorb im Dateisystem umsetzen:
`PhotoStorage.moveToTrash`, `PhotoStorage.movePhotoToTrash` und `TrashStorage`, dazu den
Wiederanlauf nach einem Absturz. Vorgabe der nutzenden Person: „Wenn wir das jetzt schon machen
können, kannst du das machen.“ (Rahmen weiterhin: Uni-Projekt, sinnvoll für diesen Kontext.)

## Verwendeter Kontext

`AGENTS.md`, `REQUIREMENTS.md` (GR-07, GR-08, FA-07, FA-09, FA-10, AK-09.x, AK-10.x, NFA-04),
ADR-003 (Copy-before-delete, Commit, Wiederanlauf, Fehlerinjektion), `ARCHITECTURE.md`,
`docs/design/SCHNITTSTELLEN.md`, die Ports aus #20 und die Services aus #21.

## Vorgaben

- Vor dem Commit keine Originaldatei entfernen; Kopien prüfen; freien Speicher prüfen.
- Fehler vor dem Commit: `StorageError`, Originale vollständig. Fehler nach dem Commit: `cleanupPending`.
- Wiederanlauf für alle Absturzpunkte aus ADR-003; Dateien aktiver Alben nie löschen.
- Zurückkopieren lässt den Eintrag bis `purge` vollständig bestehen.
- Fehlerinjektion und Integrationstests mit `@TempDir`.

## Ergebnisgrenze

Die Anwendungslogik für UC-08 (Wiederherstellungsregeln nach GR-08, automatische Bereinigung
nach A-10) gehört zur Anwendungsschicht und ist nicht Teil dieses Issues. Die Verdrahtung beim
Start (`StagingArea.removeLeftovers`, `FileTrashStorage.recover`) gehört zur UI/Composition Root (#23).
