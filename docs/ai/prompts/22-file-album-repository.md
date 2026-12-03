# Issue #22 – Lokale Datenhaltung, Teil 1: FileAlbumRepository

## Arbeitsauftrag

Setze Issue #22 („Lokale Datenhaltung im Dateisystem“) um. Wegen des Umfangs in mehreren
Pull Requests; dieser erste Teil implementiert `AlbumRepository` im Paket `infrastructure`.
Mache es so, dass es für ein Uni-Projekt passt. (Sinngemäß: „Lege los und mache so wie du denkst.“)

## Verwendeter Kontext

`AGENTS.md`, `ARCHITECTURE.md`, `docs/design/SCHNITTSTELLEN.md`, ADR-002 (JSON und Pfade),
ADR-003 (Fehler, Schreibreihenfolge, Fehlerinjektion), die Port-Verträge aus #20 und die
Anwendungsservices aus #21 (inklusive Namenssperre aus dem Review zu PR #26).

## Vorgaben

- Speicherpfad über den Konstruktor injizierbar; Tests nur mit `@TempDir`, nie in `data/`.
- Erster Start ohne Daten liefert einen leeren Zustand.
- Atomares Schreiben (temporäre Datei, Flush, atomarer Austausch); ohne atomaren Austausch ablehnen.
- Beschädigte oder unbekannte Dateien als `PersistenceError` melden, ohne sie zu verändern.
- Album- und Namenssperre innerhalb der Anwendung und prozessübergreifend.
- Neue Abhängigkeit nur mit ADR und verworfener Alternative.
- Speicherformat dokumentieren; CHANGELOG, README, TESTING und dieses Protokoll aktualisieren.

## Ergebnisgrenze

Foto-Ablage (`PhotoStorage`), Vorschauen, Papierkorb (`TrashStorage`), Recovery-Journal und die
Verdrahtung mit der UI gehören zu späteren Teilen. Eine Versionsprüfung in `save` entfällt, weil
SCHNITTSTELLEN.md sie ausdrücklich der Domäne zuordnet.
