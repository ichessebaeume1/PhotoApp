# Testkonzept

## Ziel

Die CI führt den Build und die vorhandenen Domänentests aus. Die unten beschriebenen fachlichen Abnahmetests sind mit den zugehörigen Funktionen umzusetzen.

## Vorhandene Domänentests

[AlbumTest](src/test/java/de/dhbw/photoalbum/domain/AlbumTest.java) prüft vier Fälle:

- Eine ungültige Umbenennung lässt den Albumnamen unverändert.
- Identischer Inhalt wird im selben Album abgelehnt und ist in einem anderen Album zulässig.
- Das Album akzeptiert 10.000 Fotos. Das nächste Foto wird abgelehnt und der Inhalt bleibt unverändert.
- Eine wiederverwendete Foto-ID wird abgelehnt und der Albuminhalt bleibt unverändert.

JaCoCo erstellt seinen Bericht unter `target/site/jacoco/index.html`.

## Integrationstests der Infrastruktur

[FileAlbumRepositoryTest](src/test/java/de/dhbw/photoalbum/infrastructure/FileAlbumRepositoryTest.java) arbeitet auf dem echten Dateisystem in einem temporären JUnit-Verzeichnis (`@TempDir`), nie in `data/`:

- Normalfälle: erster Start ohne Daten, Speichern und Laden nach einem Neustart, Aktualisieren, gelöschte Alben aus der Liste ausblenden, isolierte Arbeitskopien, dokumentiertes Dateiformat.
- Fehlerfälle: beschädigte Datei, regelwidriger Inhalt und unbekannte Schema-Version führen zu `PersistenceError`; die Datei bleibt unverändert.
- Fehlerinjektion (ADR-003): Scheitert der atomare Austausch oder wird er nicht unterstützt, bleibt die zuvor gespeicherte `album.json` byte-gleich erhalten, und es bleibt keine temporäre Datei zurück.
- Sperren: Album- und Namenssperre serialisieren parallele Threads, verschachtelte Sperren blockieren nicht, und nach einem Fehler wird die Sperre freigegeben. Die prozessübergreifende Wirkung beruht auf `FileChannel.lock` und wird nicht automatisiert getestet.
- Abnahmeszenario 1 (Core-Erstellung): `coreCreationIsPersistedAcrossRestart` legt Cores über den Anwendungsservice an und liest sie nach einem simulierten Neustart wieder.
- [ImportSnapshotTest](src/test/java/de/dhbw/photoalbum/infrastructure/ImportSnapshotTest.java): Snapshot ist eine exakte, von späteren Änderungen der Quelle unabhängige Kopie; Größengrenze (genau an und über der Grenze) ohne Teilkopie; fehlende und nicht lokale Quellen; Bereinigung beim Start; Formaterkennung nach Inhalt (auch bei falscher Endung und getarnten Dateien); SHA-256 gegen einen bekannten Prüfwert.
- [FilePhotoStorageTest](src/test/java/de/dhbw/photoalbum/infrastructure/FilePhotoStorageTest.java): byte-gleiche Originale, Vorschaugröße, SVG ohne Vorschau, unlesbare Bilddaten hinterlassen keine Dateien, Seitenabruf mit 150 Fotos (100 + 50, `hasMore`), Sortierungen, Vorschauen nur über das eigene Album, Papierkorb ändert noch nichts.
- Abnahmeszenario 2 (Fotoimport): [PhotoImportAcceptanceTest](src/test/java/de/dhbw/photoalbum/infrastructure/PhotoImportAcceptanceTest.java) importiert JPG, JPEG, PNG und SVG über den Anwendungsservice mit allen echten Adaptern, prüft nach einem Neustart Liste und Bytegleichheit der Originale (NFA-04, AK-NFA-04.1 für Speichern) und weist Duplikate und Nicht-Bilder ohne Dateireste ab. Die Testbilder werden im Test erzeugt.
- [FileTrashStorageTest](src/test/java/de/dhbw/photoalbum/infrastructure/FileTrashStorageTest.java) (ADR-003): Album- und Fotoeinträge mit geprüften Kopien und Ablaufzeit; Fehlerinjektion vor dem Commit (alle Originale bleiben, kein Eintrag) und nach dem Commit (`cleanupPending`, Abschluss durch den Wiederanlauf); Wiederanlauf verwirft unvollständige Einträge, setzt unterbrochene Albumlöschungen fort und entfernt nie Dateien aktiver Alben; Zurückkopieren byte-gleich (NFA-04 für die Wiederherstellung) und endgültiges Löschen; beschädigtes Manifest.
- [TrashServiceIntegrationTest](src/test/java/de/dhbw/photoalbum/infrastructure/TrashServiceIntegrationTest.java): Album löschen und Foto entfernen über die Anwendungsservices (FA-07, FA-09), jeweils auch mit fehlschlagendem Papierkorb und Rücksetzung des aktiven Zustands.
- Abnahmeszenario 3 (Wiederherstellung) ist auf Adapterebene abgedeckt: Zurückkopieren, Speichern und `purge` liefern die Memory byte-gleich zurück. Der vollständige Szenariotest folgt mit der Anwendungslogik für UC-08 (`ManageTrashUseCase`), die Frist, Ziel-Core, Mengenlimit und Duplikate nach GR-08 prüft.

## Abnahmeszenarien

Die folgenden drei Szenarien müssen in `clean verify` auf allen drei CI-Plattformen bestehen:

1. **Core-Erstellung:** gültiger Core-Name, optional gültige Beschreibung und dauerhafte lokale Anlage.
2. **Fotoimport:** unterstützt JPG, JPEG, PNG und SVG gemäß der angenommenen Formatliste; Originalbytes, Größenlimit, Titel und SHA-256-Duplikate werden geprüft.
3. **Wiederherstellung:** eine Memory wird innerhalb der 30-Tage-Frist bei freiem Platz und ohne aktives Duplikat wiederhergestellt.

Die Testklassen müssen die Szenarien mit eindeutigen JUnit-Testnamen abbilden. Smoke- und Platzhaltertests allein zählen nicht als Abnahmetests.

## Plattformabdeckung

Die GitHub-Actions-Matrix führt Maven-Wrapper, Java 21 und `clean verify` auf `ubuntu-latest`, `windows-latest` und `macos-latest` aus. Die verwendete Runner-Image-Version und Java-Version müssen aus dem CI-Lauf nachvollziehbar sein.

## Performance

NFA-01 verlangt höchstens zwei Sekunden auf dem Linux-CI-Runner mit Java 21. Für die Messung liegen vor der Messung 100 lokale Bilddateien und 100 bereits erzeugte lokale Vorschaudateien auf dem Datenträger. Gemessen wird ausschließlich die Zeit vom Öffnen des Cores bis zur Anzeige des 100. Vorschaubilds. Vorschauerzeugung ist nicht Teil der Messung.

## Löschfrist

Die Abnahmetests für FA-10 prüfen manuelle Wiederherstellung, manuelle endgültige Löschung und automatische Bereinigung beim Anwendungsstart beziehungsweise im täglichen Lauf. Abgelaufene appverwaltete Daten dürfen höchstens 24 Stunden nach Fristablauf verbleiben.
