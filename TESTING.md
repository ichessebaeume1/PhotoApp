# Testkonzept

## 1. Ziel und Überblick

Die Tests prüfen fachliches Verhalten gegen die Akzeptanzkriterien aus [REQUIREMENTS.md](REQUIREMENTS.md).
Jeder Fehlerfall prüft zusätzlich, dass der Zustand unverändert bleibt (Album, Version, Dateien).
`./mvnw clean verify` führt alle Tests aus und erzeugt den JaCoCo-Bericht unter
`target/site/jacoco/index.html`. Die CI führt denselben Befehl auf Linux, Windows und macOS aus.

Stand 04.12.2026: 119 Tests in 14 Testklassen.

| Schicht / Art | Testklassen | Tests | Eigenschaften |
|---|---|---|---|
| Domäne, Unit | `AlbumTest`, `ImportPolicyTest` | 15 | ohne Ein-/Ausgabe, schnell |
| Anwendung, Unit | `AlbumApplicationServiceTest`, `PhotoApplicationServiceTest`, `PhotoPageRequestTest` | 25 | Services mit In-Memory-Repository und Storage-Stub; Fehler werden über die Stubs ausgelöst |
| Infrastruktur, Integration | `FileAlbumRepositoryTest`, `ImportSnapshotTest`, `FilePhotoStorageTest`, `FileTrashStorageTest` | 61 | echte Dateisystem-Adapter in `@TempDir`, Fehlerinjektion über Paket-Konstruktoren |
| Ende-zu-Ende unterhalb der UI | `PhotoImportAcceptanceTest`, `TrashServiceIntegrationTest`, `ImportBoundaryTest` | 12 | Services und alle echten Adapter wie beim Start (`AppFixture`) |
| Security | `FileInputSecurityTest` | 5 | manipulierte Daten und Eingabedateien |
| Performance | `PreviewLoadPerformanceTest` | 1 | Messung für NFA-01 |

Alle Dateisystemtests arbeiten in temporären JUnit-Verzeichnissen (`@TempDir`), nie in `data/`.
Testbilder werden im Test erzeugt; es liegen keine Binärdateien im Repository.

## 2. Black-Box-Testverfahren

### 2.1 Grenzwertanalyse

Für jede Grenze wird der letzte gültige und der erste ungültige Wert getestet. Textlängen zählen
Unicode-Codepoints nach NFC-Normalisierung und Trimmen; dafür wird mit Emojis (2 UTF-16-Einheiten)
und kombinierenden Zeichen getestet.

| Grenze (Quelle) | gültig | ungültig | Testmethode |
|---|---|---|---|
| Core-Name 1–50 Zeichen (FA-04, AK-04.1/04.2) | 1, 50 | 0 (nur Leerzeichen), 51 | `AlbumTest.normalizesAlbumNamesAndCountsUnicodeCodePoints`, `AlbumApplicationServiceTest.createsAndDisambiguatesNamesUsingTheSmallestAvailableSuffix`, `invalidNewNameKeepsTheStoredName` |
| Namenszusatz passt in 50 Zeichen (A-08, AK-06.3) | 49 Zeichen + „1“ | 50 Zeichen, belegt | `AlbumApplicationServiceTest.occupiedNameWithoutRoomForASuffixIsRejectedWithoutCreatingAnAlbum`, `renameToAnOccupiedNameUsesTheSmallestFreeSuffix` |
| Beschreibung Core 0–500 (AK-08.1/08.2/08.4) | 0, 500 | 501 | `AlbumTest.normalizesDescriptionAndRejectsOverlongTextWithoutChangingVersion`, `AlbumApplicationServiceTest.descriptionBoundariesAtServiceLevel` |
| Fototitel 1–100 (AK-01.14, AK-08.3/08.5/08.6) | 1, 100 | 0, 101 | `AlbumTest.photoTextBoundariesUseNormalizedUnicodeCodePoints`, `PhotoApplicationServiceTest.photoTitleBoundariesWhenEditingMetadata`, `validatesTitleBeforeStagingAndPreservesAlbumState` |
| Fotobeschreibung 0–500 (AK-08.7/08.8) | 500 | 501 | `AlbumTest.photoTextBoundariesUseNormalizedUnicodeCodePoints`, `invalidPhotoDescriptionPreservesBothMetadataFields` |
| Dateigröße 1 B – 50.000.000 B (A-01, AK-01.7/01.8) | 1, 50.000.000 | 0, 50.000.001 | `ImportBoundaryTest.photoOfExactlyFiftyMegabytesIsImported`, `photoOneByteAboveTheLimitIsRejected`, `ImportPolicyTest.*`, `ImportSnapshotTest.fileExactlyAtTheLimitIsAccepted`, `fileAboveTheLimitIsRejectedWithoutLeavingAPartialCopy` |
| 100 aktive Fotos (AK-01.5/01.6) | 100 | 101 | `AlbumTest.acceptsOneHundredAndRejectsNextWithoutChangingState` |
| Seitengröße 0–100, Offset ≥ 0 (A-05) | 0, 100 | −1, 101 | `PhotoPageRequestTest.acceptsEmptyAndMaximumPages`, `rejectsNegativeOffsetsAndLimitsOutsideTheRange` |
| 150 Fotos im Bestand: Seite 100 + 50 (AK-05.3/05.4) | Offset 0, 100 | Offset hinter dem Ende | `FilePhotoStorageTest.pagesFollowTheNewestFirstOrderAndReportFurtherPhotos`, `emptyAndOutOfRangePagesHaveNoPreviews` |
| Leeres Album (AK-05.2) | 0 Fotos | – | `FilePhotoStorageTest.emptyAlbumOpensWithAnEmptyFirstPage` |
| Vorschau längste Seite ≤ 320 px | kleiner als 320 bleibt, größer wird verkleinert | – | `FilePhotoStorageTest.storedOriginalIsByteIdenticalAndGetsASmallPreview`, `smallJpegKeepsItsSizeInThePreview` |

Die 50-MB-Tests erzeugen echte Dateien mit 50.000.000 und 50.000.001 Byte (gültiges PNG, mit
Nullbytes aufgefüllt) und laufen über alle echten Adapter, damit die Grenze nicht nur in
`ImportPolicy`, sondern auch beim Kopieren in den Staging-Bereich stimmt.

### 2.2 Äquivalenzklassen für Importdateien

Eingabe ist eine vom Nutzer gewählte Quelle. Entscheidend ist der Inhalt, nicht der Dateiname
(A-07). Aus jeder Klasse wird mindestens ein Vertreter getestet.

| Nr. | Klasse | Vertreter im Test | Erwartung | Testmethode |
|---|---|---|---|---|
| G1 | gültiges JPEG/PNG, passende Endung | `foto.jpg`, `foto.jpeg`, `bild.png` | Import, Original byte-gleich, Vorschau | `PhotoImportAcceptanceTest.supportedFormatsAreImportedUnchangedAndSurviveARestart` |
| G2 | gültiges SVG, auch mit W3C-DOCTYPE | `grafik.svg`, `editor.svg` | Import, PNG-Vorschau über Batik, DTD wird nicht geladen | `FilePhotoStorageTest.svgIsStoredUnchangedAndGetsABoundedPreview`, `ImportSnapshotTest.svgIsOnlyDetectedForWellFormedXmlWithAnSvgRoot` |
| G3 | gültiger Inhalt, Endung in Großbuchstaben | `FOTO.JPG`, `BILD.PNG` | Import | `ImportBoundaryTest.upperCaseExtensionsAreImported` |
| G4 | gültiger Inhalt, falsche Endung | JPEG als `falsch.png` | Format nach Inhalt | `ImportSnapshotTest.formatIsDetectedFromTheContentNotTheFileName` |
| G5 | gleicher Name, anderer Inhalt | zweimal `bild.png` | beide bleiben erhalten | `ImportBoundaryTest.sameFileNameWithDifferentContentKeepsBothPhotos` |
| U1 | gleicher Inhalt im selben Album | Kopie unter neuem Namen | Duplikat, keine Datei | `PhotoImportAcceptanceTest.duplicateContentIsRejectedAndLeavesAlbumAndFilesUnchanged`, `PhotoApplicationServiceTest.duplicateIsRejectedBeforeStorageAndLeavesAlbumUnchanged` |
| U2 | Nicht-Bild mit Bildendung | Text als `.png`, EXE als `.jpg` | Ablehnung, keine Reste | `PhotoImportAcceptanceTest.unsupportedFileIsRejectedWithoutAnyStoredFile`, `FileInputSecurityTest.executableDisguisedAsImageIsRejectedWithoutLeftovers` |
| U3 | nicht unterstütztes Format | GIF | Ablehnung | `ImportSnapshotTest.unsupportedOrDisguisedContentHasNoFormatAndIsRejectedByThePolicy`, `ImportPolicyTest.rejectsEmptyOversizedAndUnsupportedImages` |
| U4 | Bildsignatur, aber kaputte Bilddaten | abgeschnittenes PNG | Ablehnung, keine Dateien | `FilePhotoStorageTest.unreadableImageDataFailsWithoutLeavingStoredFiles` |
| U4b | SVG ohne wohlgeformtes XML oder ohne `svg`-Wurzel | `kaputt.svg`, abgeschnittene SVG, HTML mit `<svg>` | Ablehnung, keine Dateien | `PhotoImportAcceptanceTest.brokenSvgIsRejectedWithoutAnyStoredFile`, `ImportSnapshotTest.svgIsOnlyDetectedForWellFormedXmlWithAnSvgRoot` |
| U5 | ungeeignete Quelle | fehlende Datei, Verzeichnis, `https:`, `jar:` | Ablehnung vor dem Kopieren | `ImportSnapshotTest.missingOrNonLocalSourcesAreRejected`, `FileInputSecurityTest.unsuitableSourcesAreRejectedBeforeCopying` |
| U6 | leere oder zu große Datei | 0 B, 50.000.001 B | Ablehnung | siehe Grenzwertanalyse |

Bei gleichem Inhalt in einem anderen Album (AK-01.4) gilt die Datei als gültig:
`AlbumTest.rejectsDuplicateContentWithoutChangeButAllowsItInAnotherAlbum`.

### 2.3 Zustandsmodell: Album und Foto im Papierkorb

Das Modell folgt ADR-003. Das atomar geschriebene Manifest ist der Commit; davor bleiben alle
Originale erhalten. Beim Entfernen eines einzelnen Fotos wird vor dem Speichern des Albums ein
Journal geschrieben, damit ein Absturz zwischen Speichern und Commit kein Foto verliert.

```mermaid
stateDiagram-v2
    [*] --> Aktiv: anlegen / importieren
    Aktiv --> Markiert: löschen bestätigt (Status gespeichert)
    Aktiv --> Journalisiert: Foto entfernen (Journal geschrieben)
    Journalisiert --> Aktiv: Absturz vor dem Speichern, Wiederanlauf verwirft Journal
    Journalisiert --> Markiert: Album ohne Foto gespeichert
    Markiert --> Aktiv: Papierkorb-Fehler vor Commit (Rücksetzung)
    Markiert --> Kopiert: Kopien geprüft
    Kopiert --> ImPapierkorb: Manifest geschrieben (Commit)
    ImPapierkorb --> ImPapierkorb: Aufräumen fehlgeschlagen (cleanupPending)
    Markiert --> Kopiert: Absturz, Wiederanlauf setzt fort
    Kopiert --> Markiert: Absturz, Wiederanlauf verwirft unvollständigen Eintrag
    ImPapierkorb --> Aktiv: zurückkopieren (UC-08, Regeln offen)
    ImPapierkorb --> [*]: endgültig löschen (purge, bei Alben auch album.json)
```

| Übergang | Auslöser | Erwartung | Testmethode |
|---|---|---|---|
| Aktiv → ImPapierkorb (Album) | Löschen bestätigt | Album ausgeblendet, Fotos im Papierkorb, Originale entfernt | `TrashServiceIntegrationTest.confirmedAlbumDeletionHidesTheAlbumAndMovesItsPhotosToTheTrash`, `FileTrashStorageTest.deletedAlbumIsCopiedVerifiedAndItsOriginalsRemoved` |
| Aktiv → ImPapierkorb (Foto) | Foto entfernt | Foto nicht mehr aktiv, Metadaten im Eintrag | `TrashServiceIntegrationTest.removedPhotoLeavesTheAlbumAndLandsInTheTrash`, `FileTrashStorageTest.removedPhotoKeepsItsMetadataInTheTrash`, `PhotoApplicationServiceTest.removedPhotoIsHandedToTheTrashWithItsMetadata` |
| Markiert → Aktiv | Fehler vor dem Commit | Album/Foto wieder aktiv an alter Position, alle Dateien vorhanden | `TrashServiceIntegrationTest.failedTrashMoveRollsTheAlbumBackAndKeepsAllFiles`, `failedPhotoTrashMoveRestoresThePhotoAtItsPosition`, `FileTrashStorageTest.failureBeforeCommitKeepsAllOriginalsAndCreatesNoEntry`, `AlbumApplicationServiceTest.failedAlbumTrashMoveRestoresActiveState`, `PhotoApplicationServiceTest.failedPhotoTrashMoveRestoresPhotoAndOriginalOrder` |
| Rücksetzung scheitert | zweiter Fehler | Album bleibt gelöscht, beide Fehler gemeldet | `AlbumApplicationServiceTest.failedRollbackKeepsTheAlbumDeletedAndReportsBothErrors` |
| ImPapierkorb (cleanupPending) | Löschen der Originale scheitert | Eintrag gültig, Wiederanlauf räumt auf | `FileTrashStorageTest.failedCleanupAfterCommitIsReportedAndFinishedByRecovery` |
| Absturz vor dem Commit | Wiederanlauf | unvollständiger Eintrag verworfen, Originale unberührt | `FileTrashStorageTest.recoveryDiscardsIncompleteEntriesWithoutTouchingOriginals` |
| Journal schreiben scheitert | Foto entfernen | Album und Papierkorb unverändert | `PhotoApplicationServiceTest.failedRemovalJournalLeavesAlbumAndTrashUntouched` |
| Journalisiert → Aktiv | Absturz vor dem Speichern des Albums | Foto bleibt aktiv, Journal verworfen | `FileTrashStorageTest.recoveryDiscardsTheJournalWhenTheAlbumStillContainsThePhoto` |
| Markiert (Foto) → ImPapierkorb | Absturz nach dem Speichern, vor dem Commit | Wiederanlauf schließt die Verschiebung mit den Metadaten aus dem Journal ab | `FileTrashStorageTest.recoveryCompletesAPhotoRemovalInterruptedAfterTheAlbumWasSaved` |
| ImPapierkorb, Journal noch vorhanden | Absturz nach dem Commit | kein zweiter Eintrag, Journal gelöscht | `FileTrashStorageTest.recoveryDropsTheJournalOfAnAlreadyCommittedPhotoRemoval` |
| Absturz nach Statusspeicherung | Wiederanlauf | Verschieben wird fortgesetzt | `FileTrashStorageTest.recoveryResumesTheTrashMoveOfAnAlbumDeletedBeforeACrash` |
| Wiederanlauf mit aktivem Album | Wiederanlauf | Dateien aktiver Alben bleiben | `FileTrashStorageTest.recoveryNeverRemovesFilesOfActiveAlbums` |
| ImPapierkorb → Aktiv | Zurückkopieren | byte-gleiche Dateien, Eintrag bis `purge` erhalten | `FileTrashStorageTest.restoreCopiesByteIdenticalFilesBackAndPurgeKeepsThemOnceActive` |
| ImPapierkorb → gelöscht | `purge` | Eintrag und Dateien entfernt | `FileTrashStorageTest.purgeDeletesTheEntryPermanently` |
| ImPapierkorb → gelöscht (Album), Neustart | `purge`, danach `recover()` | Album kommt nicht zurück | `FileTrashStorageTest.purgedAlbumStaysGoneAfterRestart` |
| Aktiv (wiederhergestellt), Eintrag noch da | `purge` | aktives Album und seine Dateien bleiben | `FileTrashStorageTest.purgeOfAnAlbumEntryKeepsTheAlbumOnceItIsActiveAgain` |
| ImPapierkorb, Kopie fehlt | Zurückkopieren | `StorageError`, nichts zurückkopiert | `FileTrashStorageTest.restoreWithAMissingCopyFailsWithoutRestoringAnyFile` |
| veraltete Version | Löschen/Entfernen mit alter Version | nichts ändert sich, Papierkorb unberührt | `AlbumApplicationServiceTest.staleRenameDoesNotChangeTheStoredAlbum`, `PhotoApplicationServiceTest.staleRemovalKeepsThePhotoAndDoesNotTouchTheTrash` |
| gelöschtes Album | ändern, importieren | Ablehnung | `AlbumTest.deletedAlbumCanBeReconstructedButCannotBeMutated`, `PhotoApplicationServiceTest.importIntoDeletedAlbumIsRejectedBeforeStaging` |

## 3. Rückverfolgbarkeit: Akzeptanzkriterium → Verfahren → Test

Verfahren: GW = Grenzwertanalyse, ÄK = Äquivalenzklassen, ZM = Zustandsmodell, FI = Fehlerinjektion,
BF = einfacher Beispielfall. Status: ✔ abgedeckt, ◐ teilweise, ○ offen.

| AK | Verfahren | Testmethode(n) | Status |
|---|---|---|---|
| AK-01.1 | BF | `PhotoImportAcceptanceTest.supportedFormatsAreImportedUnchangedAndSurviveARestart`, `PhotoApplicationServiceTest.importsSnapshotAndPersistsPhotoWithViewMetadata` | ✔ |
| AK-01.2 | ÄK G1/G2 | `PhotoImportAcceptanceTest.supportedFormatsAreImportedUnchangedAndSurviveARestart` | ✔ |
| AK-01.3 | ÄK U1 | `PhotoImportAcceptanceTest.duplicateContentIsRejectedAndLeavesAlbumAndFilesUnchanged`, `PhotoApplicationServiceTest.duplicateIsRejectedBeforeStorageAndLeavesAlbumUnchanged` | ✔ |
| AK-01.4 | ÄK | `AlbumTest.rejectsDuplicateContentWithoutChangeButAllowsItInAnotherAlbum` | ✔ |
| AK-01.5, AK-01.6 | GW | `AlbumTest.acceptsTenThousandAndRejectsNextWithoutChangingState` | ✔ |
| AK-01.7, AK-01.8 | GW | `ImportBoundaryTest.photoOfExactlyFiftyMegabytesIsImported`, `photoOneByteAboveTheLimitIsRejected` | ✔ |
| AK-01.9 | GW | Mengengrenze einzeln geprüft (AK-01.6); Mehrfachimport mit Teilübernahme gibt es noch nicht | ◐ |
| AK-01.10 | ÄK U2–U4b | `PhotoImportAcceptanceTest.unsupportedFileIsRejectedWithoutAnyStoredFile`, `brokenSvgIsRejectedWithoutAnyStoredFile`, `FilePhotoStorageTest.unreadableImageDataFailsWithoutLeavingStoredFiles`, `ImportSnapshotTest.unsupportedOrDisguisedContentHasNoFormatAndIsRejectedByThePolicy` | ✔ |
| AK-01.11 | FI | `PhotoApplicationServiceTest.failedMetadataCommitCleansUpStoredFileAndDoesNotPersistPhoto`, `FilePhotoStorageTest.unreadableImageDataFailsWithoutLeavingStoredFiles` | ✔ |
| AK-01.12 | ÄK G3 | `ImportBoundaryTest.upperCaseExtensionsAreImported` | ✔ |
| AK-01.13 | ÄK G5 | `ImportBoundaryTest.sameFileNameWithDifferentContentKeepsBothPhotos` | ✔ |
| AK-01.14 | GW | `PhotoApplicationServiceTest.validatesTitleBeforeStagingAndPreservesAlbumState` | ✔ |
| AK-02.1 | – | Dialog in der UI; manuell im Usability-Test (T5) | ○ |
| AK-03.1 | ZM | `PhotoApplicationServiceTest.importIntoDeletedAlbumIsRejectedBeforeStaging` | ◐ (Fall „kein Core gewählt“ ist UI) |
| AK-04.1, AK-04.2 | GW | `AlbumTest.normalizesAlbumNamesAndCountsUnicodeCodePoints`, `FileAlbumRepositoryTest.coreCreationIsPersistedAcrossRestart` | ✔ |
| AK-04.3 | FI | `AlbumApplicationServiceTest.failedSaveWhileCreatingLeavesTheAlbumListUnchanged`, `FileAlbumRepositoryTest.failedCommitKeepsThePreviouslySavedAlbumAndLeavesNoTemporaryFile` | ✔ |
| AK-04.4, AK-04.5 | BF | `AlbumApplicationServiceTest.createsAndDisambiguatesNamesUsingTheSmallestAvailableSuffix` | ✔ |
| AK-04.6 | GW | `AlbumTest.normalizesAlbumNamesAndCountsUnicodeCodePoints` | ✔ |
| AK-05.1 | ZM | `TrashServiceIntegrationTest.removedPhotoLeavesTheAlbumAndLandsInTheTrash` | ✔ |
| AK-05.2 | GW | `FilePhotoStorageTest.emptyAlbumOpensWithAnEmptyFirstPage` | ✔ |
| AK-05.3, AK-05.4 | GW | `FilePhotoStorageTest.pagesFollowTheNewestFirstOrderAndReportFurtherPhotos` | ✔ (Nachladen beim Scrollen ist UI) |
| AK-05.5 | BF | `FilePhotoStorageTest.alphabeticalOrderUsesTheTitle` | ◐ (Fotos; Core-Liste nur manuell in der UI) |
| AK-05.6 | – | Drag-and-drop in der UI; manuell im Usability-Test (T7) | ○ |
| AK-06.1 | BF | `AlbumApplicationServiceTest.renameToAnOccupiedNameUsesTheSmallestFreeSuffix` | ◐ (ID/Fotos nicht ausdrücklich geprüft) |
| AK-06.2 | GW | `AlbumApplicationServiceTest.invalidNewNameKeepsTheStoredName`, `AlbumTest.invalidRenamePreservesName` | ✔ |
| AK-06.3 | GW | `AlbumApplicationServiceTest.renameToAnOccupiedNameUsesTheSmallestFreeSuffix`, `occupiedNameWithoutRoomForASuffixIsRejectedWithoutCreatingAnAlbum` | ✔ |
| AK-07.1, AK-07.3 | – | Sicherheitsabfrage ist UI; `AlbumApplicationServiceTest.deletePreviewDoesNotChangeAlbumAndUnknownAlbumIsRejected` prüft die Vorschau | ◐ |
| AK-07.2 | ZM | `TrashServiceIntegrationTest.confirmedAlbumDeletionHidesTheAlbumAndMovesItsPhotosToTheTrash` | ◐ (Frist früher gelöschter Fotos nicht geprüft) |
| AK-08.1, AK-08.2, AK-08.4 | GW | `AlbumApplicationServiceTest.descriptionBoundariesAtServiceLevel`, `AlbumTest.normalizesDescriptionAndRejectsOverlongTextWithoutChangingVersion` | ✔ |
| AK-08.3, AK-08.5, AK-08.6 | GW | `PhotoApplicationServiceTest.photoTitleBoundariesWhenEditingMetadata`, `AlbumTest.photoTextBoundariesUseNormalizedUnicodeCodePoints` | ✔ |
| AK-08.7, AK-08.8 | GW | `AlbumTest.photoTextBoundariesUseNormalizedUnicodeCodePoints`, `invalidPhotoDescriptionPreservesBothMetadataFields` | ✔ |
| AK-09.1 | ZM | `TrashServiceIntegrationTest.removedPhotoLeavesTheAlbumAndLandsInTheTrash`, `FileTrashStorageTest.removedPhotoKeepsItsMetadataInTheTrash`, `recoveryCompletesAPhotoRemovalInterruptedAfterTheAlbumWasSaved` | ✔ |
| AK-09.2 | ZM | wie AK-09.1; Anzahl sinkt, aber nicht an der Mengengrenze getestet | ◐ |
| AK-10.2 | ZM | `FileTrashStorageTest.purgeDeletesTheEntryPermanently`, `purgedAlbumStaysGoneAfterRestart` | ◐ (Adapter; UC-08 fehlt) |
| AK-10.1, AK-10.3–AK-10.8 | ZM/GW | Zurückkopieren auf Adapterebene getestet; Regeln (Frist, Mengenlimit, Duplikat) gehören zu UC-08 `ManageTrashUseCase`, noch nicht implementiert | ○ |
| AK-NFA-01.1 | Messung | `PreviewLoadPerformanceTest.firstHundredStoredPreviewsAreLoadedWithinTwoSeconds` | ◐ (ohne Swing-Zeichnen, siehe §6) |
| AK-NFA-02.1 | – | Meldungstexte sind kurz; die Wortzählung wird im Usability-Test geprüft | ○ |
| AK-NFA-03.1 | BF | CI-Matrix, Abnahmeszenarien 1 und 2 (§8) | ◐ (Szenario 3 fehlt bis UC-08) |
| AK-NFA-04.1 | BF | `PhotoImportAcceptanceTest.supportedFormatsAreImportedUnchangedAndSurviveARestart`, `FileTrashStorageTest.restoreCopiesByteIdenticalFilesBackAndPurgeKeepsThemOnceActive` | ✔ |

Offene Punkte betreffen die Oberfläche (manuell im Usability-Test) oder UC-08 (`ManageTrashUseCase`). Sie werden mit
dem Usability-Test bzw. mit UC-08 geprüft und hier nachgetragen.

## 4. Coverage je Schicht

JaCoCo-Bericht eines lokalen Laufs (`./mvnw clean verify`, 119 Tests, nach dem Merge der Oberfläche aus #28):

| Schicht | Zeilen | Zweige | Bemerkung |
|---|---|---|---|
| `domain` | 92 % (210/229) | 78 % | Album, Photo, ImportPolicy |
| `application.service` | 92 % (154/168) | 67 % | Anwendungsservices |
| `application` (DTOs, Fehler) | 86–93 % | 88 % | Records und Fehlertypen |
| `application.port` | 0 % (0/3) | – | nur Default-Methoden der Schnittstellen |
| `infrastructure` | 89 % (617/696) | 81 % | Dateisystem-Adapter |
| `ui` | 0 % (0/422) | 0 % | Swing-Oberfläche (`Main`) |
| **gesamt** | **65 %** | **52 %** | |
| gesamt ohne `ui` | 90 % | 78 % | |

**Interpretation.** Hohe Coverage beweist nur, dass Code ausgeführt wurde, nicht, dass das Ergebnis
geprüft wird. Deshalb prüft jeder Fehlerfall den Zustand nach dem Fehler (Album, Version,
Dateien), und die Black-Box-Tabellen oben zeigen, welche fachlichen Fälle tatsächlich geprüft
sind. Mehrere offene Akzeptanzkriterien (UC-08, UI) tauchen in der Coverage gar nicht auf, weil der
Code noch fehlt; 90 % ohne UI heißt also nicht „90 % der Anforderungen“. Umgekehrt sagt der
Gesamtwert von 65 % wenig über die Qualität: Er sinkt nur, weil die Oberfläche hinzugekommen ist,
die ohne automatisierte UI-Tests gar nicht abgedeckt ist.

Die verbleibenden Lücken sind bewusst nicht mit Tests gefüllt:

- `PhotoApplicationService` (61 % Zweige): fehlende Prüfungen sind `null`-Parameter, die
  `Objects.requireNonNull` abfängt. Tests dafür würden nur Coverage erhöhen.
- `FileLocks`, `DataFiles`, `Sha256ImageHasher`: `IOException`-Pfade beim Öffnen von Sperr- und
  Datendateien. Sie lassen sich ohne Eingriff in das Betriebssystem kaum auslösen und geben nur
  eine fachliche Fehlermeldung weiter.
- `FileTrashStorage`: seltene Kombinationen im Wiederanlauf, z. B. ein Fehler beim Aufräumen
  oder ein beschädigtes Journal während des Wiederanlaufs selbst. Sie werden protokolliert und beim
  nächsten Start erneut versucht.
- `ui` (422 Zeilen): Die Oberfläche enthält nach AGENTS.md keine Geschäftsregeln, sondern ruft nur
  Use Cases auf; deren Regeln sind oben getestet. Swing-Tests wären aufwendig und auf CI-Runnern
  ohne Bildschirm instabil. Die UI wird deshalb manuell im Usability-Test geprüft.

## 5. Security-Tests für Dateieingaben

[FileInputSecurityTest](src/test/java/de/dhbw/photoalbum/infrastructure/FileInputSecurityTest.java)
geht davon aus, dass Eingabedateien und gespeicherte JSON-Daten manipuliert sein können.

| Bedrohung | Test | Erwartung |
|---|---|---|
| Pfad-Traversal über `storageRef` in einer manipulierten `album.json` | `manipulatedStorageReferenceCannotMoveFilesOutsideTheDataDirectory` | `StorageError`; fremde Datei unverändert, Album zurückgesetzt, kein Papierkorbeintrag |
| Pfad-Traversal und absolute Pfade über `previewRef` | `manipulatedPreviewReferenceCannotReadOutsideFiles` | kein Lesen außerhalb des Datenverzeichnisses |
| ausführbare Datei mit Bildendung | `executableDisguisedAsImageIsRejectedWithoutLeftovers` | Ablehnung, kein Foto, kein Staging-Rest |
| SVG mit `<script>` und `onload` | `svgWithScriptIsStoredUnchangedAndRenderedWithoutRunningTheScript` | Original unverändert gespeichert; die Vorschau zeigt den Zustand ohne Skript (blau statt rot). Batik hat Skripte abgeschaltet, zusätzlich liegt keine Skript-Engine (Rhino) im Klassenpfad; der Test sichert das auch bei späteren Abhängigkeitsupdates ab |
| Verzeichnis, `https:`, `jar:` als Quelle | `unsuitableSourcesAreRejectedBeforeCopying` | Ablehnung vor dem Kopieren |
| SVG mit Entity-Bombe („Billion Laughs“) | `ImportSnapshotTest.svgEntityExpansionBombIsNotDetectedAsSvg` | Parser-Grenze greift, kein SVG |
| SVG mit externem DTD-Verweis (XXE, Netzzugriff) | `ImportSnapshotTest.svgIsOnlyDetectedForWellFormedXmlWithAnSvgRoot` | DTD wird nicht geladen, Test läuft offline |
| vorhandene, aber nicht lesbare Daten | `FileAlbumRepositoryTest.albumsPathThatCannotBeListedIsReportedInsteadOfLookingEmpty`, `albumFileThatCannotBeReadIsReportedInsteadOfNotFound`, `FileTrashStorageTest.unreadableManifestIsReportedAndTheEntryIsKept` | `PersistenceError` statt „leer“; der Wiederanlauf löscht nichts |

Weitere Schutzmaßnahmen mit eigenen Tests: Größengrenze schon beim Kopieren
(`ImportSnapshotTest.fileAboveTheLimitIsRejectedWithoutLeavingAPartialCopy`), Formaterkennung nach
Inhalt statt Endung, beschädigte oder regelwidrige `album.json` wird abgelehnt und nicht verändert
(`FileAlbumRepositoryTest.corruptAlbumFileIsReportedAndLeftUntouched`,
`storedAlbumViolatingDomainRulesIsRejected`), beschädigtes Papierkorb-Manifest
(`FileTrashStorageTest.corruptManifestIsReported`).

## 6. Performance (NFA-01)

[PreviewLoadPerformanceTest](src/test/java/de/dhbw/photoalbum/infrastructure/PreviewLoadPerformanceTest.java)
baut die Bedingungen aus A-06 nach: 100 Bilder (800 × 600) mit bereits erzeugten Vorschauen liegen
vor der Messung auf dem Datenträger. Gemessen wird von neu erzeugten Adaptern (wie nach einem
Neustart) über den Seitenabruf bis zum dekodierten 100. Vorschaubild. Der Test schlägt fehl, wenn
die Zeit über 2 Sekunden liegt, und gibt Betriebssystem, Java-Version und Teilzeiten aus.

| Umgebung | Gesamt | Seite | Vorschauen lesen | dekodieren |
|---|---|---|---|---|
| lokal, Windows 11, Java 25 (4 Läufe) | 1,15–1,41 s | ca. 30 ms | 0,54–0,74 s | 0,59–0,67 s |
| **CI `ubuntu-latest` (Image ubuntu-26.04, 20261129.15.1), Java 21.0.13** | **0,29 s** | 4 ms | 192 ms | 95 ms |
| CI `windows-latest` (windows-2025-vs2026, 20261129.326.1), Java 21.0.13 | 0,51 s | 1 ms | 119 ms | 390 ms |
| CI `macos-latest` (macos-26-arm64, 20261130.0538.1), Java 21.0.13 | 0,25 s | 2 ms | 139 ms | 112 ms |

Maßgeblich für AK-NFA-01.1 ist der Linux-Runner: 0,29 s bei einem Budget von 2 s (CI-Lauf
[47351132462](https://github.com/ichessebaeume1/PhotoApp/actions/runs/47351132462), PR #29, 04.12.2026).
Der Wert schwankt von Lauf zu Lauf; der Test gibt ihn bei jedem Lauf im Log aus.

**Grenzen der Messung.** Die Zeit für das Zeichnen in Swing ist nicht enthalten; die Oberfläche lädt Vorschauen asynchron, das Zeichnen wird nicht automatisiert gemessen.

**Befund bei großen Alben.** Jeder Vorschauabruf liest die `album.json` zweimal (Prüfung im
Service und Eigentumsprüfung im Adapter). Bei 100 Fotos ist das unkritisch. Bei einem Album mit
10.000 Fotos ist die Datei rund 100-mal größer; eine Hochrechnung aus einem lokalen Versuch ergab
etwa 10 Sekunden für 100 Vorschauen. NFA-01 fordert nur den Fall mit 100 Fotos, die
Nutzererfahrung bei vollen Alben wäre aber schlecht. Vorschlag: eigenes Issue, z. B. Vorschauen
einer Seite mit einer einzigen Albumprüfung lesen, und Aufnahme als Risiko in
[RISK_ANALYSIS.md](RISK_ANALYSIS.md).

## 7. Usability

Die Oberfläche ist seit #28 auf `main`; der Usability-Test kann jetzt durchgeführt werden. Aufgaben, Messgrößen und Protokollvorlage:
[docs/testing/USABILITY.md](docs/testing/USABILITY.md). Ergebnisse werden dort nach der
Durchführung eingetragen.

## 8. Regressionstests

- **Refactoring:** `657322b refactor(#22): bündle gemeinsame Datei- und JSON-Hilfen` ändert kein
  Verhalten. Abgesichert ist das durch die unveränderte Testsuite, die vor und nach dem Commit
  grün war. Für spätere Refactorings gilt dasselbe: Tests werden im Refactoring-Commit nicht
  angepasst.
- **Change Request:** Der Änderungsantrag folgt in Block 6 ([CHANGE_REQUEST.md](CHANGE_REQUEST.md)).
  Vor der Umsetzung werden die betroffenen Akzeptanzkriterien als Tests ergänzt; die übrigen
  Tests sichern ab, dass sich unbetroffenes Verhalten nicht ändert.
- Jeder Pull Request führt die vollständige Suite auf drei Plattformen aus.

## 9. Evaluation der KI-Funktion

Die KI-Funktion ist nur entworfen (ADR-004). Das Eval-Set für `DescriptionSuggester` mit Fällen
für beide Guardrails steht in [docs/ai/EVAL_SET.md](docs/ai/EVAL_SET.md).

## 10. Abnahmeszenarien

Die folgenden drei Szenarien müssen in `clean verify` auf allen drei CI-Plattformen bestehen:

1. **Core-Erstellung:** gültiger Core-Name, optional gültige Beschreibung und dauerhafte lokale
   Anlage. Test: `FileAlbumRepositoryTest.coreCreationIsPersistedAcrossRestart`.
2. **Fotoimport:** JPG, JPEG, PNG und SVG, Originalbytes, Größenlimit, Titel und SHA-256-Duplikate.
   Tests: `PhotoImportAcceptanceTest`, `ImportBoundaryTest`.
3. **Wiederherstellung:** eine Memory wird innerhalb der 30-Tage-Frist bei freiem Platz und ohne
   aktives Duplikat wiederhergestellt. Auf Adapterebene abgedeckt
   (`FileTrashStorageTest.restoreCopiesByteIdenticalFilesBackAndPurgeKeepsThemOnceActive`); der
   vollständige Szenariotest folgt mit UC-08 (`ManageTrashUseCase`).

Smoke- und Platzhaltertests allein zählen nicht als Abnahmetests.

## 11. Plattformabdeckung

Die GitHub-Actions-Matrix führt Maven-Wrapper, Java 21 und `clean verify` auf `ubuntu-latest`,
`windows-latest` und `macos-latest` aus. Runner-Image und Java-Version stehen im Log jedes Laufs.
Die prozessübergreifende Wirkung der Dateisperren (`FileChannel.lock`) wird nicht automatisiert
getestet; innerhalb der JVM prüfen `FileAlbumRepositoryTest.albumLockSerializesConcurrentOperations`
und `nameLockSerializesConcurrentOperations` die Serialisierung.

## 12. Löschfrist

Die Abnahmetests für FA-10 prüfen manuelle Wiederherstellung, manuelle endgültige Löschung und
automatische Bereinigung beim Anwendungsstart beziehungsweise im täglichen Lauf. Abgelaufene
appverwaltete Daten dürfen höchstens 24 Stunden nach Fristablauf verbleiben. Die Ablaufzeit wird
bereits gespeichert (`FileTrashStorageTest.deletedAlbumIsCopiedVerifiedAndItsOriginalsRemoved`);
die Bereinigung selbst gehört zu UC-08.

## Regressionen für CR-1

`SharedPhotoIntegrationTest` prüft Wiederverwendung des Originals, Duplikatablehnung, gemeinsame
Metadaten nach Neustart, Wiederherstellung, endgültige Löschung, Tag-Grenzen und Trefferzahlen
vor der Seiteneinteilung. Der Kapazitätstest prüft 100/101; der bestehende Paginationstest
verwendet ein lesbares Bestandsalbum oberhalb des Limits.
