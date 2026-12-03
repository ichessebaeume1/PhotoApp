# Issue #22 – Lokale Datenhaltung, Teil 2: Fotoimport im Dateisystem

## Arbeitsauftrag

Nach Teil 1 (`FileAlbumRepository`, PR #27) mit Issue #22 weitermachen: die Importports
`PhotoStorage` (ohne Papierkorb), `ImageFactsInspector` und `ImageHasher` im Paket
`infrastructure` umsetzen. Vorgabe der nutzenden Person: „Lege los und mache so wie du denkst.
Das hier ist ein Projekt für die Uni, also mache es so, dass es für diesen Kontext passt.“

## Verwendeter Kontext

`AGENTS.md`, `REQUIREMENTS.md` (GR-01, GR-03, GR-11, A-05, AK-05.3, NFA-04), `ARCHITECTURE.md`,
`docs/design/SCHNITTSTELLEN.md`, ADR-002, ADR-003, die Ports aus #20 und `PhotoApplicationService` aus #21.

## Vorgaben

- Snapshot mit Größengrenze; Prüfung, Hash und Ablage lesen dieselben Bytes.
- Format nach Inhalt erkennen; die fachliche Entscheidung bleibt bei `ImportPolicy`.
- Originale byte-gleich speichern (NFA-04); keine halbe Ablage bei Fehlern.
- Vorschauen für die Seitenanzeige; Zugriff nur über das eigene Album.
- Ports aus #20 nicht ändern; Abweichungen von ADRs dokumentieren.
- Tests mit `@TempDir`, Abnahmeszenario Fotoimport mit allen echten Adaptern.

## Ergebnisgrenze

Papierkorb (`moveToTrash`, `movePhotoToTrash`, `TrashStorage`), Journal und Wiederanlauf nach
ADR-003 folgen in Teil 3. Die Verdrahtung mit der UI gehört zu #23.
