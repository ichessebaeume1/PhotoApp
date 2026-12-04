# Changelog

## [Unreleased]

### Added
- Fotos mit gemeinsamem Original und Metadaten mehreren Alben zuordnen, Tags bearbeiten
  und Albumansichten nach Tag filtern. Der Papierkorb erhält wiederherstellbare
  Zuordnungen. Neue Zuordnungen sind auf 100 Fotos pro Album begrenzt. (#11)
- Swing-Benutzeroberfläche für Albumverwaltung und Fotoverwaltung; Main verdrahtet
  Dateisystem-Adapter, Anwendungsservices und UI. Daten werden unter `~/.photo-album`
  gespeichert und beim Start werden Staging-Reste sowie Papierkorb-Einträge wiederaufbereitet.
  Fachliche und technische Fehler werden in Dialogen verständlich angezeigt. (#23)
- SVG-Dateien erhalten beim Import eine begrenzte PNG-Vorschau; Batik-Rendering deaktiviert
  Skripte und externe Ressourcen und verwendet den abgesicherten XML-Parser.
- Tests für Block 5: Fehler- und Grenzfälle der Anwendungsservices, Security-Tests für
  Dateieingaben, Grenzwerttests für 50 MB, Performance-Messung für NFA-01 und leeres Album
  (AK-05.2). TESTING.md mit Black-Box-Verfahren, Rückverfolgbarkeit, Coverage-Interpretation,
  Security, Performance und Regression neu geschrieben. Usability-Protokollvorlage
  (`docs/testing/USABILITY.md`) und Eval-Set für die entworfene KI-Funktion
  (`docs/ai/EVAL_SET.md`). (#10)

### Fixed
- Fotobeschreibungen werden in Fotoansichten mitgeliefert, angezeigt und beim Bearbeiten
  wieder im Eingabefeld vorbelegt. Albumaktionen verwenden nach Änderungen die aktuelle
  Albumversion, damit Umbenennen nicht sporadisch an einem veralteten Stand scheitert.
- UI-Use-Cases und Vorschaulesen laufen asynchron; Fotos werden anfangs in 100er- und danach
  in 50er-Seiten mit wählbarer Sortierung nachgeladen. Mehrfachimporte verwenden den eingegebenen
  Titel für alle ausgewählten Fotos.
- `FileAlbumRepository`: Alben werden als JSON im lokalen Dateisystem gespeichert, mit atomarem
  Schreiben, Album- und Namenssperren sowie Fehlerbehandlung für beschädigte Dateien. Speicherformat
  in ARCHITECTURE.md dokumentiert, Integrationstests mit `@TempDir`. (#22)
- ADR-005: Jackson als JSON-Bibliothek. (#22)
- Fotoimport im Dateisystem: `StagingArea` (Snapshot mit Größengrenze), `FileImageFactsInspector`
  (Formaterkennung nach Inhalt), `Sha256ImageHasher` und `FilePhotoStorage` (unveränderte
  Originale, PNG-Vorschauen, Seitenabruf, Vorschauzugriff). Abnahmeszenario Fotoimport als
  Integrationstest. (#22)
- Papierkorb im Dateisystem (`FileTrashStorage`): Copy-before-delete mit byteweiser Prüfung, Manifest als
  Commit, Zurückkopieren, endgültiges Löschen und Wiederanlauf nach Absturz gemäß ADR-003. (#22)
- Fachliche Album-/Fotoregeln und Anwendungsfälle für Albumverwaltung, Fotoimport,
  Vorschauen, Metadaten, Entfernen und Löschen gemäß Issue #21 implementiert.
- Unit-Tests für Anwendungsservices mit In-Memory-Repository und Foto-Storage-Stubs ergänzt.
- Java-Verträge für Domäne, Anwendungsfälle und Outbound-Ports samt fachlichen Fehlertypen bereitgestellt. (#20)

### Fixed
- Review zu PR #27: Ein endgültig gelöschtes Album kehrt nach einem Neustart nicht mehr in den
  Papierkorb zurück. Das Entfernen eines Fotos wird vor dem Speichern journalisiert, damit ein
  Absturz kein Foto verliert. Das Zurückkopieren bricht bei fehlender Kopie ab, nicht lesbare
  Daten werden als Fehler statt als „leer“ gemeldet, und SVGs müssen wohlgeformtes XML sein. (#22)

### Changed
- `PhotoStorage.movePhotoToTrash` erhält das entfernte Foto statt nur der ID, damit der Papierkorb es wiederherstellen kann. (#22)
- ADR-002: Originale und Vorschauen liegen unter `data/photos/` und `data/previews/` statt im Albumverzeichnis. (#22)
- Architekturreview #17 umgesetzt: ImportPolicy entscheidet über ImageFacts, Album besitzt die
  Versionsprüfung beim Löschen, PhotoView/TrashResult und der Konfliktpfad sind modelliert;
  Architekturtexte und Diagrammquellen abgeglichen.
- Projektdokumentation mit Implementierungsstand und Anforderungen abgeglichen. Vorlagen für Änderungsanträge und KI-Nutzung sowie eine Risikoübersicht ergänzt. (#4)
- Block-2-Anforderungen übernommen und als Soll-Verhalten von der aktuellen Implementierung abgegrenzt.
- Architektur und README weisen Cloud-, Medien- und Plattformanforderungen sowie offene Entscheidungen aus.
- Reviewer-Feedback eingearbeitet: lokale Java-21-Systemgrenze, messbare NFA, getrennte Entscheidungen/Annahmen, Dateiformate und KI-/Sicherheitsabschnitt.
- CI-Build um Windows-, macOS- und Linux-Runner erweitert.
- Review-Abnahme präzisiert: drei Abnahmeszenarien, angenommene Formatliste, Bereinigungszeitpunkt und Ausgangszustand des Performance-Tests.

## [0.1.0-SNAPSHOT] - 2026-11-04

### Added
- Initiales Projektgerüst mit Maven-Wrapper, Java 21, Swing-Platzhalter und CI-Konfiguration.

## Block-3-Entwurf

- Architektur, ADRs, CRC und PlantUML mit Fehlerpfaden ergänzt.
- Album/Photo-Grundlagen mit 10.000-Limit und Duplikatprüfung ergänzt.
- Offene Anforderungen und noch ausstehendes Teamreview dokumentiert.
