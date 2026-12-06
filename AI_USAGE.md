# KI-Nutzung

Dieses Protokoll hält fest, wie KI bei der Projektarbeit eingesetzt wurde und welche Vorschläge übernommen, verändert oder verworfen wurden. KI-unterstützte Pull Requests erhalten das Label `ai-assisted`.

## Block 3 – Architekturentwurf und Konsistenzprüfung
- **Aufgabe/Ziel:** Block-3-Artefakte anhand Anforderungen, Anleitung, Feedback und bestehendem
  Projektgerüst erstellen; 10.000 Fotos pro Album berücksichtigen.
- **Werkzeug/Modell:** ChatGPT / Codex, GPT-6; genaue Laufzeitvariante nicht angezeigt.
  [Arbeitsauftrag und Kontext](docs/ai/prompts/03-block3-architecture.md).
- **Ergebnis:** ARCHITECTURE.md, vier ADRs, CRC-Karten, Schnittstellen, KI-Entwurf,
  vier PlantUML-Diagramme mit PNGs sowie Album/Photo-Grundlagen mit Invariantentests.
- **Kritische Bewertung (KI-Selbstprüfung):** Lehrbeispiel 100 Fotos passt nicht zu eigenen
  Anforderungen; 10.000 beibehalten. Das vorhandene Screenshot-Sequenzdiagramm zeigt
  keinen Speicher-/Move-Fehlerpfad; ergänzte Pfade sind notwendig. Status zuerst allein schützt
  nicht gegen teilweise destruktives Verschieben: Copy-before-delete und Recovery erforderlich.
  Diagramme sind Zielentwurf, kein Nachweis implementierter Persistenz oder Web-App.
- **Übernommener Vorschlag:** Ursprünglich ImageFileValidator als Port mit Dateiadapter, damit
  Anwendung keinen direkten Dateizugriff enthält. Im Architekturreview #17 präzisiert zu
  ImageFactsInspector plus fachlicher Entscheidung durch ImportPolicy. Konsistenzprüfung:
  Pfeilnamen gegen Empfängeroperationen.
- **Verworfener Vorschlag:** Einfach nach beliebigem Move-Fehler `deletedAt` zurücksetzen.
  Begründung: nach einem Teil-Move könnten Originale fehlen; stattdessen definierter
  Copy-before-delete-Vertrag (ADR-003). Ebenso keine ungeklärte 100-Foto-Grenze übernehmen.
- **Entscheidung/Stand:** KI liefert einen prüfbaren Entwurf; menschliche fachliche Bewertung,
  Partnerreview und Freigabe stehen aus. Dieser Eintrag behauptet keine Teamentscheidung.

## Issue #4 – Projektdokumentation

- **Aufgabe/Ziel** Abgleich der Markdown-Dateien mit dem Code, den Anforderungen und der Build-Konfiguration.
- **Werkzeug** Codex.
- **Ergebnis** Dokumentationskorrekturen, Risikoübersicht und Vorlagen für Änderungsanträge und KI-Einträge.
- **Bewertung** Belegte Projektentscheidungen und Annahmen aus den Anforderungen übernommen. Für das Vorgehensmodell fehlt im Checkout eine belastbare Quelle. Der bisher leere Abschnitt wurde entfernt.
- **Reviewstand** Teamreview ausstehend.

## Issue #17 – Review Architektur v1 (Block 3)

- **Aufgabe/Ziel** Reviewhinweise zu fachlichem Regelbesitz, Versionsprüfung, Sequenz- und
  Klassendiagrammkonsistenz sowie UI-/Domänengrenze umsetzen.
- **Werkzeug und Modell** Copilot SDK in VS Code; genaue Modellvariante nicht ausgewiesen.
- **Ergebnis** ImportPolicy entscheidet anhand technischer ImageFacts; Album ist alleiniger
  Besitzer der Bestätigungsversion; PhotoView und TrashResult schließen fehlende DTO-Verträge.
  CRC, Schnittstellen, Architektur, ADR-003 und PlantUML-Quellen entsprechend abgeglichen.
- **Übernommen** Technische Dateifakten vom Adapter trennen; Fachentscheidung in die Domäne
  verlagern. Veraltete Löschbestätigungen als `VersionConflict` im Album ablehnen. UI erhält
  nur PhotoView. Fehlende Rückgabetypen und der Konfliktzweig sind ergänzt.
- **Bereits im Checkout erledigt** Die im Review erwähnten Links auf nicht vorhandene
  Block-3-Status-/PDF-/Prüfprotokolldateien waren in der aktuellen README und Architekturdatei
  nicht mehr enthalten; daher keine weitere Linkänderung.
- **Bewertung/Abgrenzung** Der Review betrifft den Block-3-Zielentwurf; noch nicht vorhandene
  Use Cases und Adapter wurden nicht als produktiver Code vorgezogen. Benannte
  Import-/Domänenfehler in der Java-Grundlage bleiben für Block 4 vorgemerkt.
- **Überprüfung und Reviewstand** Maven-Validierung nach Dokument-/Diagrammänderung;
  erneute Teamprüfung steht aus.

## Issue #20 – Vertragsbasis

- **Aufgabe/Ziel** Die kompilierten Domänen-, Port- und Use-Case-Verträge für #21 bis #23 bereitstellen.
- **Werkzeug** OpenAI Codex (GPT-6, genaue Modellvariante unbekannt).
- **Ergebnis** Java-Verträge, benannte Fehler, angepasste Domänentests und aktualisierte Projektdokumentation. [Arbeitsauftrag mit Kontext](docs/ai/prompts/20-vertragsbasis.md).
- **Übernommen** `ImageFactsInspector`, Versionsprüfung in `Album` und `PhotoView` gemäß dem gemergten Architekturreview #17.
- **Überprüfung und Reviewstand** Maven-Wrapper mit Java 21 ausgeführt. Die Schnittstellen für Albumsperre, Vorschauzugriff und Papierkorb sind im Teamreview abzustimmen.

## Issue #21 – Domänenlogik und Anwendungsfälle

- **Aufgabe/Ziel** Geschäftsregeln aus `REQUIREMENTS.md` in `domain` erzwingen und die
  Anwendungsfall-Verträge aus #20 ausschließlich über ihre Repository-/Storage-Ports umsetzen.
  [Arbeitsauftrag und Scope](docs/ai/prompts/21-domain-application.md).
- **Werkzeug und Modell** Copilot SDK in VS Code; genaue Modellvariante nicht ausgewiesen.
- **Ergebnis** Album- und Fotoregeln inklusive Unicode-Normalisierung, Versionsführung und
  Soft-Delete; Services für Albumverwaltung/Löschen und Fotoimport/-verwaltung; fokussierte
  Anwendungsservicetests mit In-Memory-Stubs.
- **Kritische Bewertung und Abgrenzung** Storage- und Repository-Adapter sind nicht Teil dieses
  Issues und bleiben aus der Domäne sowie den Services heraus. Wiederherstellung und persistenter
  Papierkorb benötigen die Folge-Ports/Adapter. Ein Import wird vor dem Metadaten-Commit bereinigt;
  ein fehlgeschlagener Papierkorb-Commit stellt den gespeicherten aktiven Zustand wieder her.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal ausgeführt; Teamreview ausstehend.

## Issue #22 – Lokale Datenhaltung, Teil 1 (FileAlbumRepository)

- **Aufgabe/Ziel** `AlbumRepository` im Dateisystem umsetzen: JSON je Album, atomares Schreiben,
  Album- und Namenssperren, Fehlerbehandlung, Dokumentation des Formats.
  [Arbeitsauftrag und Scope](docs/ai/prompts/22-file-album-repository.md).
- **Werkzeug und Modell** Claude Code (Claude Opus 5.5) in VS Code.
- **Ergebnis und betroffene Dateien** `FileAlbumRepository`, `AlbumDocument`, `FileLocks` in
  `infrastructure`; `FileAlbumRepositoryTest` mit `@TempDir`; Jackson in `pom.xml`; ADR-005;
  Speicherformat in ARCHITECTURE.md Abschnitt 7; README, TESTING, CHANGELOG, ADR-002.
- **Übernommene oder verworfene Vorschläge mit Begründung**
  - Issue in mehrere PRs aufgeteilt, weil alle Persistenz-Ports in einem PR nicht sinnvoll
    reviewbar wären (AGENTS.md: kleine, fokussierte Änderungen).
  - Jackson statt Gson oder eigenem Parser (ADR-005).
  - Versionsprüfung in `save` aus dem Issue bewusst nicht umgesetzt: SCHNITTSTELLEN.md und
    ADR-003 ordnen sie ausschließlich `Album` zu.
  - Für die Fehlerinjektion aus ADR-003 gibt es einen paketinternen Konstruktor mit austauschbarem
    Dateiaustausch; produktiv wird immer der atomare Austausch verwendet.
  - Beschädigte Albumdateien brechen auch `findAll` mit `PersistenceError` ab, statt sie still zu
    überspringen, damit keine Daten unbemerkt fehlen und die Namensprüfung vollständig bleibt.
    Eine benutzerfreundlichere Behandlung (Album sperren, Rest anzeigen) ist im Team zu klären.
  - Prozessübergreifende Sperren nicht automatisiert getestet (zweiter JVM-Prozess in der CI wäre
    aufwendig und fehleranfällig); im Testkonzept vermerkt.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal grün (45 Tests). Teamreview ausstehend.

## Issue #22 – Lokale Datenhaltung, Teil 2 (Fotoimport)

- **Aufgabe/Ziel** Importports im Dateisystem umsetzen: Snapshot, Formaterkennung, SHA-256,
  Ablage mit Vorschaubildern, Seitenabruf und Vorschauzugriff.
  [Arbeitsauftrag und Scope](docs/ai/prompts/22-file-photo-storage.md).
- **Werkzeug und Modell** Claude Code (Claude Opus 5.5) in VS Code.
- **Ergebnis und betroffene Dateien** `StagingArea`, `FileImageFactsInspector`, `Sha256ImageHasher`,
  `FilePhotoStorage` in `infrastructure`; `ImportSnapshotTest`, `FilePhotoStorageTest`,
  `PhotoImportAcceptanceTest`, `TestImages`; ADR-002, ARCHITECTURE.md Abschnitt 7, README,
  TESTING, CHANGELOG.
- **Übernommene oder verworfene Vorschläge mit Begründung**
  - Originale unter `data/photos/` statt im Albumverzeichnis (ADR-002 angepasst), weil
    `store(staged)` keine Album-ID erhält. Verworfen: den Port aus #20/#21 erneut ändern.
  - Aufnahmedatum = Importzeitpunkt; deckt sich mit AK-05.3. Verworfen: EXIF auslesen
    (zusätzliche Bibliothek, Sortierdatum laut OFFENE_ENTSCHEIDUNGEN.md noch offen).
  - Keine SVG-Vorschau; verworfen: Zusatzbibliothek zum SVG-Rendern ohne Teamentscheidung.
  - Sortierung in `loadPage` über `Album.sort` auf einer Arbeitskopie, damit die Regel in der
    Domäne bleibt und nicht in der Infrastruktur dupliziert wird.
  - Papierkorbmethoden melden vorerst `StorageError`; dadurch setzen die Services den Zustand
    zurück, und es wird nichts gelöscht, bis Teil 3 vorliegt.
  - Testbilder werden im Test erzeugt statt als Binärdateien eingecheckt.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal grün (68 Tests). Teamreview ausstehend.

## Issue #22 – Lokale Datenhaltung, Teil 3 (Papierkorb und Wiederanlauf)

- **Aufgabe/Ziel** Papierkorb im Dateisystem nach ADR-003: Verschieben mit Copy-before-delete,
  Auflisten, Zurückkopieren, endgültiges Löschen und Wiederanlauf nach Absturz.
  [Arbeitsauftrag und Scope](docs/ai/prompts/22-file-trash-storage.md).
- **Werkzeug und Modell** Claude Code (Claude Opus 5.5) in VS Code.
- **Ergebnis und betroffene Dateien** `FileTrashStorage`, `TrashManifest`, `DataFiles`, `JsonSupport`
  in `infrastructure`; Port `PhotoStorage.movePhotoToTrash` und `PhotoApplicationService`;
  `FileTrashStorageTest`, `TrashServiceIntegrationTest`, `AppFixture`; ARCHITECTURE.md, ADR-003,
  SCHNITTSTELLEN.md, README, TESTING, CHANGELOG.
- **Übernommene oder verworfene Vorschläge mit Begründung**
  - Port-Korrektur: `movePhotoToTrash(albumId, photo)` statt `photoId`, weil das Foto nach dem
    Speichern nicht mehr im Album steht und sonst nicht wiederherstellbar wäre. Verworfen: die
    Reihenfolge in `removePhoto` umzudrehen, da ADR-003 „zuerst Status speichern“ festlegt.
  - Das Eintragsverzeichnis ohne Manifest dient als Journal; das atomar geschriebene Manifest ist
    der Commit. Verworfen: eine separate Journaldatei, weil sie für den Wiederanlauf keine
    zusätzliche Information liefert.
  - Byteweiser Vergleich jeder Kopie vor dem Commit und Prüfung des freien Speichers (ADR-003).
  - Dateien, die ein aktives Album referenziert, werden nie gelöscht, auch nicht beim Wiederanlauf.
  - Die Aufbewahrungsdauer wird von außen übergeben, damit die 30-Tage-Regel nicht in der
    Infrastruktur festgeschrieben ist.
  - Nicht umgesetzt: Anwendungslogik für UC-08 (`ManageTrashUseCase`), weil sie zur
    Anwendungsschicht gehört und nicht zu diesem Infrastruktur-Issue.
  - Gemeinsame Hilfen (`DataFiles`, `JsonSupport`) als eigener, verhaltensneutraler Refactoring-Commit.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal grün (84 Tests). Teamreview ausstehend.

## Issue #22 – Überarbeitung nach Review (PR #27)

- **Aufgabe/Ziel** Die fünf Review-Kommentare zu PR #27 beheben: endgültiges Löschen eines Albums,
  Absturz beim Entfernen eines Fotos, fehlende Kopien beim Zurückkopieren, Lesefehler und
  beschädigte SVGs.
- **Werkzeug und Modell** Claude Code (Claude Opus 5.5) in VS Code.
- **Ergebnis und betroffene Dateien** `FileTrashStorage`, `PhotoRemovalJournal` (neu),
  `FileAlbumRepository`, `FileImageFactsInspector`, `FilePhotoStorage`; Port
  `PhotoStorage.recordPhotoRemoval` und `PhotoApplicationService.removePhoto`; Tests in
  `FileTrashStorageTest`, `FileAlbumRepositoryTest`, `ImportSnapshotTest`,
  `PhotoImportAcceptanceTest`, `PhotoApplicationServiceTest`; ARCHITECTURE.md, ADR-003,
  SCHNITTSTELLEN.md, CHANGELOG.
- **Übernommene oder verworfene Vorschläge mit Begründung**
  - Alle fünf Kommentare wurden am Code nachvollzogen und übernommen, jeweils als eigener
    `fix`-Commit mit Test, der mit dem alten Code fehlschlägt.
  - Journal je Foto als eigene Datei außerhalb von `trash/`, damit der Wiederanlauf es nicht als
    unvollständigen Eintrag verwirft. Verworfen: das Album erst nach dem Papierkorb-Commit zu
    speichern, weil ADR-003 „zuerst Status speichern“ festlegt.
  - SVG-Prüfung mit dem SAX-Parser des JDK statt einer SVG-Bibliothek: keine neue Abhängigkeit,
    streamend auch bei 50 MB, externe Entitäten und DTDs abgeschaltet.
  - Lesefehler-Tests simulieren „vorhanden, aber nicht lesbar“ mit einer Datei an Stelle eines
    Verzeichnisses bzw. einem Verzeichnis an Stelle einer Datei, weil Dateirechte unter Windows anders
    funktionieren als unter Linux und macOS.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal grün (97 Tests). Erneutes Review ausstehend.

## Issue #23 – Benutzeroberfläche und Release-Verdrahtung

- **Aufgabe/Ziel** Die Swing-Platzhalteroberfläche durch eine nutzbare Album- und
  Fotoverwaltung ersetzen, die vorhandenen Use-Cases verdrahten und Projektdokumentation
  aktualisieren. [Arbeitsauftrag mit Kontext](docs/ai/prompts/23-ui-release.md).
- **Werkzeug und Modell** Copilot SDK in VS Code; genaue Modellvariante nicht ausgewiesen.
- **Ergebnis** Swing-Oberfläche mit Album- und Fotoaktionen, verständlicher Fehleranzeige,
  lokaler Datenverdrahtung sowie aktualisiertem README und Changelog.
- **Übernommene oder verworfene Vorschläge** Die UI greift ausschließlich über Use-Case-
  Schnittstellen auf die Anwendung zu. Direkte Dateisystemzugriffe und Geschäftslogik in der
  Oberfläche wurden vermieden. Keine Commits, Tags oder GitHub-Aktionen ausgeführt.
- **Überprüfung und Reviewstand** Lokaler Maven-Gesamtbuild wird geprüft; Teamreview steht aus.

## PR #28 – UI-Review-Kommentare

- **Aufgabe/Ziel** Fünf offene UI-Review-Kommentare zu blockierenden Aktionen, Sortierung und
  seitenweisem Nachladen, SVG-Vorschauen und Mehrfachimport-Titeln bearbeiten.
  [Arbeitsauftrag](docs/ai/prompts/28-ui-review.md).
- **Werkzeug und Modell** Copilot SDK in VS Code; genaue Modellvariante nicht ausgewiesen.
- **Ergebnis** Use-Case-Aufrufe und Vorschaulesen asynchron gemacht, Sortierauswahl ergänzt,
  initial 100 und danach 50 Fotos beim Scrollen nachladen, SVGs sicher zu PNG-Vorschauen rendern
  und den eingegebenen Titel bei Mehrfachimporten verwenden.
- **Überprüfung und Reviewstand** Lokale Tests werden ausgeführt. Es wurden keine Commits,
  Pushes oder Änderungen an GitHub-Review-Threads vorgenommen.

## Issue #10 – Tests (Block 5)

- **Aufgabe/Ziel** Testnachweise für Block 5: Unit- und Integrationstests mit Normal-, Fehler- und
  Grenzfällen, Black-Box-Verfahren, Rückverfolgbarkeit, Coverage-Interpretation, Security-,
  Performance- und Regressionstests, Usability-Protokoll und Eval-Set für die KI-Funktion.
  [Arbeitsauftrag und Scope](docs/ai/prompts/10-tests.md).
- **Werkzeug und Modell** Claude Code (Claude Opus 5.5) in VS Code.
- **Ergebnis und betroffene Dateien** Neue Tests in `AlbumApplicationServiceTest`,
  `PhotoApplicationServiceTest`, `FilePhotoStorageTest`; neue Testklassen `FileInputSecurityTest`,
  `ImportBoundaryTest`, `PreviewLoadPerformanceTest`; Test-Stubs `InMemoryAlbumRepository`,
  `StubPhotoStorage`. TESTING.md neu, `docs/testing/USABILITY.md`, `docs/ai/EVAL_SET.md`, CHANGELOG.
- **Übernommene oder verworfene Vorschläge mit Begründung**
  - Tests nur für fachliche Fälle; ungetestete `null`-Prüfungen und `IOException`-Pfade sind in
    TESTING.md begründet statt mit Tests für die Coverage aufgefüllt.
  - Die 50-MB-Grenze wird mit echten Dateien über alle Adapter geprüft, nicht nur in `ImportPolicy`.
  - Performance-Befund: Bei 10.000 Fotos liest jeder Vorschauabruf die `album.json` zweimal
    (hochgerechnet etwa 10 s für 100 Vorschauen). Nicht im Test-Issue behoben, weil es eine
    Produktänderung ist; als eigenes Issue und Risiko vorgeschlagen.
  - Usability-Test nur als Vorlage, weil die Oberfläche (#23) fehlt; keine erfundenen Ergebnisse.
  - Eval-Set als Entwurf, weil die KI-Funktion nach ADR-004 nicht aktiviert ist.
  - Offene Akzeptanzkriterien (UI, UC-08) sind in der Rückverfolgbarkeit als offen markiert.
- **Überprüfung und Reviewstand** `mvnw clean verify` lokal grün (117 Tests nach dem Rebase auf die Review-Korrekturen zu #27). Teamreview ausstehend.

## Vorlage für künftige Einträge

- **Issue oder PR** …
- **Aufgabe/Ziel** …
- **Werkzeug und Modell, soweit bekannt** …
- **Ergebnis und betroffene Dateien** …
- **Übernommene oder verworfene Vorschläge mit Begründung** …
- **Überprüfung und Reviewstand** …

## Issue #11 – Change Request CR-1
- **Aufgabe/Ziel:** Auftrag auswerten, Impact Analysis vor Codeänderungen erstellen und CR-1 umsetzen.
- **Werkzeug:** Codex. Übernommen wurden der zentrale Metadatensatz bei Wiederverwendung und Tests mit echten lokalen Dateien.
- **Verworfener Ansatz:** Mehrfaches Überschreiben derselben Metadaten in einzelnen Albumdateien. Ein Teilausfall könnte widersprüchliche Ansichten erzeugen.
- **Teamreview:** Kapazitätsentscheidung, Bestandsdaten und Wiederherstellung geteilter Fotos prüfen.

## Issue #13 – Risikoanalyse und Release-Entscheidung (Block 6)

- **Aufgabe/Ziel** Risiken, Freigabekriterien, Rollout, Migration, Rücksicherung und KI-Governance für die lokale Desktop-Anwendung dokumentieren.
- **Werkzeug** OpenAI Codex. Geprüfte Quellen sind Issue #13, die Dokumentation und Tests auf `c71a702` sowie der zugehörige GitHub-Actions-Lauf.
- **Ergebnis** [RISK_ANALYSIS.md](RISK_ANALYSIS.md) enthält eine begründete Bewertung. Die endgültige Entscheidung und das Review liegen beim Team.
