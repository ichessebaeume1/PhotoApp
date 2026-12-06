# Risikoanalyse und Release-Entscheidung

Bewertungsstand 6. Dezember 2026. Geprüft wurde der Stand von `main` auf Commit
[`c71a702`](https://github.com/ichessebaeume1/PhotoApp/commit/c71a702b648bba633fcb93bae2a2d016c9eb18b8)
für [Issue #13](https://github.com/ichessebaeume1/PhotoApp/issues/13). Bewertet wird die
Produktivnutzung der lokalen Desktop-Anwendung mit echten Fotobeständen unter Java 21.

## Risikomatrix

Wahrscheinlichkeit und Auswirkung sind qualitative Einschätzungen. Bei der Auswirkung
bedeutet **hoch** möglicher Datenverlust oder Blockade einer Kernaufgabe, **mittel**
eine merkliche Einschränkung oder zusätzlicher Aufwand. Die Verantwortlichkeiten sind
für die Freigabe vorgesehen und vom Team zu bestätigen.

| ID | Art und Risiko | Wahrscheinlichkeit und Begründung | Auswirkung und Begründung | Maßnahme und Verantwortung |
| --- | --- | --- | --- | --- |
| R1 | Produkt – Ein geteiltes Original wird zu früh endgültig gelöscht. | Niedrig. Referenzprüfung und Regressionstests decken aktive und wiederherstellbare Verweise ab. Reale Altbestände und Unterbrechungen bleiben eine zusätzliche Belastung für den Dateizustand. | Hoch. Ist die letzte vorhandene Originaldatei weg, können weitere Albumzuordnungen und der Papierkorb sie nicht wiederherstellen. | Felix (CR-1, #11) und Tim (Persistenz, #22) prüfen die Lösch- und Wiederanlauffälle im Pilotbestand. Vor jedem Pilot-Update das gesamte Datenverzeichnis sichern und die Rücksicherung erproben (G2, G3). |
| R2 | Produkt – Nach einem Update oder Rückwechsel stimmen Alben, Tags, Vorschauen und Papierkorbeinträge nicht mehr zusammen. | Mittel. Schema 1 bleibt lesbar, doch die gemeinsame Fotoidentität führt zusätzliche Metadaten und Verweise ein. Eine vollständige Update- und Rücksicherungsprobe mit Altbestand ist nicht protokolliert. | Hoch. Fotos können in der Anwendung fehlen oder Änderungen an gemeinsamen Metadaten verloren gehen. | Tim und Felix prüfen Upgrade, Neustart und Rücksicherung auf getrennten Kopien eines Bestands der vorherigen Version. Sollbestand und Ergebnisse je Prüfschritt protokollieren (G3). |
| R3 | Produkt – Nutzer:innen scheitern an Import, Löschbestätigung oder Wiederherstellung. | Mittel. Die Fachlogik ist automatisiert geprüft, das Usability-Protokoll enthält noch keine Ergebnisse. Die Vorschau-Messung umfasst das Zeichnen in Swing nicht. | Hoch. Kernabläufe können ohne Hilfe scheitern. Eine missverstandene Löschbestätigung kann zum Verlust lokaler Daten führen. | Sarah (UI, #23) moderiert die Aufgaben aus dem Usability-Protokoll. Tim (Tests, #10) dokumentiert die Ergebnisse und misst die Vorschau bis zur sichtbaren Anzeige (G4). |
| R4 | Projekt – Ein grüner Build wird als Freigabe eines anderen oder unvollständig geprüften Stands verstanden. | Mittel. Die Build-Matrix ist grün, während die manuelle Abnahme und der Abschlusscheck aus #14 noch ausstehen. | Mittel. Abnahme und Fehleranalyse müssen wiederholt werden, wenn Build, Nachweise und Tag auf unterschiedliche Stände zeigen. | Inessa (#13) hält Commit, Gates und Belege zusammen. Jonas (#14) gleicht nach Review und Merge den bestätigten Commit mit dem Abgabestand und den Tags ab (G1, G3–G5). |

## Quality Gates

Die Bewertung gilt für den oben genannten Commit. Ergebnisse aus dem Pilotbetrieb
und der Abgabeprüfung müssen bei der nächsten Entscheidung ergänzt werden.

| Gate | Kriterium | Status und Beleg |
| --- | --- | --- |
| G1 – Build und Tests | `clean verify` mit Java 21 auf Linux, Windows und macOS für denselben Commit. | **Erfüllt.** [GitHub Actions für `c71a702`](https://github.com/ichessebaeume1/PhotoApp/actions/runs/47382843755) meldet auf allen drei Plattformen 123 Tests ohne Fehler, Fehlschläge oder übersprungene Tests. |
| G2 – Integrität im Dateisystem | Fotoimport und bytegleiche Speicherung, Schutz geteilter Originale bis zum letzten Verweis, Wiederherstellung und Löschfrist durch Integrationstests belegen. | **Erfüllt.** `PhotoImportAcceptanceTest`, `SharedPhotoIntegrationTest`, `FileTrashStorageTest` und `TrashServiceIntegrationTest` sind im geprüften Lauf grün. Siehe [Testkonzept](TESTING.md) und [CR-1](CHANGE_REQUEST.md). |
| G3 – Update und Rücksicherung | Mit einer repräsentativen Kopie des bisherigen Datenbestands das Upgrade, einen Neustart und die Rückkehr zur vorherigen Version durchführen. Alben, Originale, gemeinsame Metadaten und Papierkorb mit dem erwarteten Stand abgleichen. | **Nicht erfüllt.** [ADR-006](docs/adr/ADR-006-geteilte-fotos.md) beschreibt das Lesen älterer Metadaten. Ein Protokoll für das vollständige Update mit Rücksicherung liegt im geprüften Repository-Stand nicht vor. |
| G4 – Bedienbarkeit und sichtbare Ladezeit | Usability-Test durchführen und auswerten. Mindestens 80 % der Aufgaben ohne Hilfe und SUS ≥ 68. Die Löschbestätigung und Wiederherstellung müssen verständlich sein. Für AK-NFA-01.1 die Zeit bis zur sichtbaren Anzeige des 100. Vorschaubilds messen. | **Nicht erfüllt.** Das [Usability-Protokoll](docs/testing/USABILITY.md) ist eine Vorlage. [TESTING.md](TESTING.md#6-performance-nfa-01) belegt die Ladezeit der Daten und Vorschauen, enthält aber keine Zeitmessung des Zeichnens in Swing. |
| G5 – Freigabe nachvollziehbar | Teamfreigabe für diese Bewertung und den konkreten Release-Commit dokumentieren. Belege und Versionsstand für die abschließende Repository-Prüfung eindeutig zuordnen. | **Nicht erfüllt.** Die Bewertung steht zur Teamprüfung. Die abschließende [Repository-Prüfung #14](https://github.com/ichessebaeume1/PhotoApp/issues/14) ist offen. |
| G6 – KI im Betrieb | Kein aktiver KI-Adapter im Startpfad. KI-Unterstützung bei Änderungen dokumentieren und durch Menschen prüfen lassen. | **Erfüllt für den geprüften Produktstand.** Die [Anwendungsverdrahtung](src/main/java/de/dhbw/photoalbum/ui/Main.java) bindet keinen KI-Anbieter ein. [ADR-004](docs/adr/ADR-004-ki.md), [AI_USAGE.md](AI_USAGE.md) und [AGENTS.md](AGENTS.md) dokumentieren Entwurf, Nutzung und Review-Regeln. |

## Rollout, Migration und Rollback

1. **Vorbereiten.** Vorherige Version und Kandidatencommit festhalten. Anwendung beenden
   und das gesamte Verzeichnis `~/.photo-album` getrennt sichern. Die vorherige Version
   auf einer separaten Kopie der Sicherung starten und prüfen, ob der Bestand vollständig
   geladen wird. Für Pilot und Rücksicherung jeweils eigene Testprofile verwenden, da
   [der Startpfad](src/main/java/de/dhbw/photoalbum/ui/Main.java) das Verzeichnis unter
   `user.home` öffnet und beim Start bereits Bereinigungen ausführt.
2. **Update auf einer Kopie proben.** Einen Altbestand mit Alben, einzelnen und gleichen
   Originalen sowie vorhandenen Papierkorbeinträgen öffnen. Ältere JSON-Dateien beginnen
   ohne Tags und mit Revision 0. Bereits separat gespeicherte Foto-IDs mit gleichem Hash
   bleiben separat. Gemeinsame Metadaten entstehen bei einer neuen gemeinsamen Zuordnung,
   wie in [ADR-006](docs/adr/ADR-006-geteilte-fotos.md) beschrieben. Alte Metadaten nicht
   von Hand umschreiben. Nach Import, Tag-Änderung, Entfernen, Wiederherstellen und Neustart
   Alben und Papierkorb erneut prüfen. Originale anhand der Prüfsummen abgleichen.
3. **Pilot durchführen.** Zuerst intern mit freigegebenen Testbildern. Build und
   Java-Version, Betriebssystem, Prüfsummen, Abweichungen und Rücksicherung dokumentieren.
   Bei fehlenden Originalen, widersprüchlichen Metadaten, nicht wiederherstellbaren
   Einträgen oder fehlgeschlagener Rücksicherung den Pilot stoppen. Eine breitere Freigabe
   kommt erst nach erneuter Gate-Prüfung und Teamfreigabe infrage.
4. **Bei Bedarf zurückrollen.** Kandidaten beenden und seinen Datenstand getrennt sichern,
   damit Fehler und seit dem Update hinzugekommene Daten nachvollziehbar bleiben. Die
   geprüfte Sicherung vor dem Update in einem separaten Profil mit der vorherigen Version
   öffnen und anhand von Albumanzahl, Original-Prüfsummen und Papierkorbeinträgen prüfen.
   Erst nach diesem Abgleich die vorherige Version mit dem wiederhergestellten Bestand
   betreiben. Änderungen seit dem Update separat sichten und gegebenenfalls neu importieren.

## KI-Governance

Der KI-Port und das [Eval-Set](docs/ai/EVAL_SET.md) sind Teil des Entwurfs. Für diese
Freigabe bleibt die KI-Funktion deaktiviert. Eine spätere Aktivierung braucht eine
eigene Entscheidung zu Einwilligung, Datenminimierung, Anbieter und Übertragung,
dazu Tests anhand des Eval-Sets und ein Teamreview. Bei KI-Unterstützung während der
Entwicklung keine privaten Fotos, Zugangsdaten oder Bestandsdateien in Prompts geben.
Ergebnisse anhand von Anforderungen, Repository und Tests prüfen. KI-Nutzung in
[AI_USAGE.md](AI_USAGE.md) erfassen und den betreffenden PR mit `ai-assisted` kennzeichnen.
Die Freigabeentscheidung liegt beim Team.

## Release-Entscheidung

**Nein zur Produktivfreigabe des geprüften Stands.** G1, G2 und G6 sind erfüllt. Die
fehlende Update- und Rücksicherungsprobe (G3) lässt die Datenrisiken R1 und R2 offen.
Ohne Usability-Test und vollständige Ladezeitmessung (G4) bleibt R3 unzureichend
beurteilt. Der Nachweis der Freigabe für einen konkreten Stand (G5) fehlt ebenfalls (R4).
Der Stand eignet sich für eine interne Demo mit Testdaten. Nach Pilot, Rücksicherungsprobe
und Teamreview werden die Gates am vorgesehenen Release-Commit erneut bewertet.
Der Tag `block-6` dokumentiert den Blockabschluss und wird erst gesetzt, wenn alle
Block-6-Aufgaben auf `main` gemergt sind.
