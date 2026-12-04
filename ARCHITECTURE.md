# Architektur und Entwurf – Block 3
Status: Entwurf für Teamreview · Grundlage: [Anforderungen](REQUIREMENTS.md) und Projektbeschreibung §8.
Die Diagramme beschreiben die Abläufe und Komponenten des Zielentwurfs.

## 1. Rahmen und Schichten
Verbindlich aus euren Angaben: **100 Fotos pro Album**, 50 MB je Datei, Albumname 1–50
Zeichen und nicht nur Leerzeichen, SHA-256-Duplikatprüfung innerhalb eines Albums.
JPG, JPEG, PNG und SVG sind als Teamannahme festgehalten (A-09). Textgrenzen stehen in GR-04 und GR-05.

`ui → application → domain`; `infrastructure → application/domain`.
Die Domäne kennt weder Swing noch Dateipfade oder JSON. Anwendungsfälle koordinieren Ports;
Adapter führen technische Ein-/Ausgaben aus. Dadurch bleiben Regeln für weitere Oberflächen
wiederverwendbar und ohne Dateisystem testbar. Die Startverdrahtung gehört in einen späteren
Composition Root außerhalb der fachlichen UI. Siehe [ADR-001](docs/adr/ADR-001-ports.md).

![Schichten](docs/design/architektur.png)

## 2. Komponenten und Regeln
| Komponente | Verantwortung |
|---|---|
| Album, Photo | Albumname, Kapazität, albumlokale Hash-Eindeutigkeit; Fotoidentität, Ablage-/Vorschaureferenzen und Metadaten |
| AddPhotoUseCase | Import: Snapshot, Validieren, Hash, Regelprüfung, Kopieren, Metadaten speichern |
| DeleteAlbumUseCase | Vorschau, Bestätigung, zuerst Löschstatus speichern, dann Papierkorb |
| AlbumRepository | `findById`, `findAll`, `save`; repository-weite Namenssperre für atomare Eindeutigkeitsprüfung; `AlbumSummary` ohne Bilddaten |
| PhotoStorage | unveränderlicher Import-Snapshot, Ablage, seitenweise Vorschaubilder, sicherer Papierkorb |
| ImageFactsInspector | **Port** für technische Fakten aus einem Snapshot; FileImageFactsInspector ermittelt Größe und erkanntes Format |
| ImageHasher | SHA-256 des validierten Snapshots; Adapter Sha256ImageHasher |
| PhotoController | UI-Aufrufe und Darstellung, kurze Fehlermeldungen; keine Geschäftsregeln |

Album prüft die 100-Grenze und Hash-Eindeutigkeit selbst in `checkCanAdd`/`addPhoto`.
Album erhöht seine Version bei jeder erfolgreichen Zustandsänderung, einschließlich
Hinzufügen, Entfernen, Umbenennen, enthaltenen Fotometadaten sowie Löschen und Wiederherstellen.
Album prüft den Namen im Konstruktor und in `rename`. Die geplante Metadatenbearbeitung
berücksichtigt die Textgrenzen aus GR-05. `ImageFactsInspector` meldet technische Fakten
(Größe und erkanntes Format); `ImportPolicy.check(facts)` entscheidet als Domänenregel über
Größenlimit und erlaubte Formate und meldet eine Ablehnung als `ValidationError`.
[CRC-Karten](docs/design/CRC.md)
und [Schnittstellen](docs/design/SCHNITTSTELLEN.md) konkretisieren die Verantwortlichkeiten.

![Klassen](docs/design/klassen.png)

## 3. Abläufe und Fehler
[Foto hinzufügen](docs/design/foto-hinzufuegen.png): `stage` erzeugt eine unveränderliche,
begrenzt große Kopie; Validierung, Hash und Import verwenden dieselben Bytes. Bei Duplikat,
Limit oder Validierungsfehler bleibt das Album unverändert. Erst Bild ablegen, dann JSON
atomar speichern; scheitert das Speichern, wird die neue Datei bereinigt. Ein fehlgeschlagenes
Bereinigen hinterlässt nur eine verwaiste Datei für die Startbereinigung.
Mehrfachimport ruft diesen Ablauf einzeln auf; bereits erfolgreiche Fotos bleiben erhalten,
überzählige werden abgewiesen und zusammengefasst gemeldet. Ein einzelner Schreibprozess
serialisiert Änderungen je Album einschließlich Hash-/Limitprüfung.
Der Fototitel wird als Parameter mit dem Foto übergeben und vor dem Staging in der Domäne
nach GR-05 und A-01 geprüft: außen trimmen, NFC, 1–100 Unicode-Codepoints.

[Album löschen](docs/design/album-loeschen.png): Vorschau enthält Fotoanzahl und Version;
`Album.markAsDeleted(at, expectedVersion)` ist alleiniger Besitzer der fachlichen
Versionsprüfung und wirft bei veralteter Bestätigung `VersionConflict`, ohne den Zustand zu
ändern. Bei Erfolg steigt die Version; dann wird `deletedAt` gespeichert und `moveToTrash`
aufgerufen. Der Adapter liefert `TrashResult(cleanupPending)` nach erfolgreichem Commit.
Dieser Port kopiert zunächst vollständig und prüft die Kopien, bevor aktive Dateien entfernt
werden. Scheitert er vor dem Commit, bleiben Originale vollständig und der Status wird
zurückgesetzt. Scheitert auch das Zurücksetzen, bleibt das Album als gelöscht markiert;
Recovery erhält die Dateien. Kein Erfolg wird vorgetäuscht. Abbruch verändert nichts.
Details zu Absturz, Teilfehler und endgültigem Löschen: [ADR-003](docs/adr/ADR-003-fehler.md).
Speicherformat und Pfade: [ADR-002](docs/adr/ADR-002-json.md).

## 4. Große Alben und Plattformen
Metadaten enthalten Hashes und Referenzen. Beim Öffnen eines Cores werden bis zu 100
Vorschauen vorgeladen, danach folgen Blöcke zu 50 in der jeweiligen Sortierreihenfolge
(GR-11, A-05). Die UI hält dafür einen begrenzten Vorschaupuffer. NFA-01 verlangt die
Anzeige der ersten 100 bereits gespeicherten Vorschaubilder binnen zwei Sekunden unter den
Bedingungen aus A-06. Die Messung steht aus.

Der Prüfungsumfang umfasst die lokale Desktop-Anwendung für Windows, macOS und Linux.
Web, Cloud, Mobile und gemeinsames Teilen liegen im Vision-Backlog.

## 5. Optionale KI-Komponente – Won’t implement
`DescriptionSuggester` (Anwendungsport) und `LlmDescriptionSuggester` (Infrastrukturadapter)
sind entworfen, nicht aktiviert. Vor Anfrage: explizite Zustimmung, erlaubtes Bild und
EXIF-/Personendaten-Minimierung; danach: Länge, Inhalt und untrusted Text prüfen.
Ausgabe bleibt ein Vorschlag; Speichern erfordert menschliche Übernahme.
Der Agent „Fotos aufräumen“ hat maximal vier Tools mit Freigabeprüfung im Code,
nicht nur im Prompt: [KI-Entwurf/Tool-Liste](docs/design/KI.md), [ADR-004](docs/adr/ADR-004-ki.md).

## 6. Stand und offene Entscheidungen
Vorhanden sind die Swing-Benutzeroberfläche, die fachlichen Album-/Fotoregeln und die
Anwendungsservices für Albumverwaltung, Fotoimport, Vorschauen, Metadaten, Entfernen und
Albumlöschung (#21). Die UI ruft ausschließlich Use-Case-Verträge auf und erhält die
Fehler als verständliche Dialogmeldungen. Services arbeiten ausschließlich gegen die
Verträge für Use Cases, Ports und fachliche Fehler (#20). `FileAlbumRepository` speichert
Alben im Dateisystem (#22, siehe Abschnitt 7), Fotoimport, Ablage, Vorschauen, Papierkorb
und Wiederanlauf übernehmen die Dateisystem-Adapter aus #22. Die Hauptklasse verdrahtet
Adapter und Services und startet den Papierkorb-Wiederanlauf vor der Oberfläche (#23).
Die Anwendungslogik für UC-08 (`ManageTrashUseCase`: Wiederherstellungsregeln nach GR-08,
automatische Bereinigung nach A-10) ist noch nicht umgesetzt. Die noch zu bestätigenden
Annahmen und offenen Entwurfsfragen stehen unter
[Offene Entscheidungen](docs/design/OFFENE_ENTSCHEIDUNGEN.md). Das Teamreview steht aus.

## 7. Speicherformat der Albummetadaten
`FileAlbumRepository` (Paket `infrastructure`) setzt `AlbumRepository` um. Das Datenverzeichnis
wird im Konstruktor übergeben; Tests verwenden ein temporäres Verzeichnis (`@TempDir`).

| Pfad | Inhalt |
|---|---|
| `<daten>/albums/<albumId>/album.json` | Metadaten eines Albums einschließlich Fotoeinträgen, ohne Bildbytes |
| `<daten>/locks/album-<albumId>.lock` | Sperrdatei je Album (`withAlbumLock`) |
| `<daten>/locks/album-names.lock` | Sperrdatei für die Namensprüfung über alle Alben (`withAlbumNameLock`) |
| `<daten>/photos/<photoId>` | Unverändertes Original (NFA-04); `storageRef` = `photos/<photoId>` |
| `<daten>/previews/<photoId>.png` | Vorschau, längste Kante höchstens 320 px; nur für JPEG/PNG |
| `<daten>/staging/<token>/original` | Import-Snapshot, wird nach dem Import und beim Start entfernt |
| `<daten>/trash/<entryId>/files/` | Geprüfte Kopien der Originale und Vorschauen eines Papierkorbeintrags |
| `<daten>/trash/<entryId>/manifest.json` | Commit-Markierung und Metadaten des Eintrags (Album oder einzelnes Foto) |
| `<daten>/trash-journal/<photoId>.json` | Journal einer Fotoentfernung, vor dem Speichern des Albums geschrieben und nach dem Commit gelöscht |

Beispiel `album.json` (Schema-Version 1, UTF-8, Zeitpunkte in ISO-8601/UTC):

```json
{
  "schemaVersion" : 1,
  "id" : "0f8b6c1e-4d2a-4f53-9a51-2c3e7d9b1a40",
  "name" : "Urlaub 2026",
  "description" : "Mit Freunden",
  "version" : 4,
  "deletedAt" : null,
  "photos" : [ {
    "id" : "6a1d2c3b-7e8f-4a5b-9c0d-1e2f3a4b5c6d",
    "hash" : "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
    "storageRef" : "photos/6a1d2c3b-7e8f-4a5b-9c0d-1e2f3a4b5c6d",
    "previewRef" : null,
    "capturedAt" : "2026-11-20T10:15:30Z",
    "title" : "Strand",
    "description" : null
  } ]
}
```

- **Schreiben:** temporäre Datei im Albumverzeichnis schreiben, auf den Datenträger flushen,
  dann atomar ersetzen (ADR-002). Ein Fehler lässt die alte `album.json` unverändert. Unterstützt
  das Dateisystem keinen atomaren Austausch, wird das Speichern mit `PersistenceError` abgelehnt.
- **Lesen:** Fehlt das Datenverzeichnis, ist die Albumliste leer (erster Start). Unlesbare,
  beschädigte oder regelwidrige Dateien sowie eine unbekannte `schemaVersion` führen zu
  `PersistenceError`; die Datei wird nicht verändert. Technische Details gehen ins Log.
- **Sperren:** Innerhalb der Anwendung über `ReentrantLock`, zwischen Prozessen über eine
  Betriebssystem-Dateisperre (`FileChannel.lock`). Verschachtelte Sperren desselben Threads sind erlaubt.
- `save` prüft keine Bestätigungsversion; das bleibt Aufgabe von `Album` (Abschnitt 3).
- `findAll` liefert eine stabile technische Reihenfolge nach ID. Die fachliche Sortierung nach
  GR-11 ist nicht Aufgabe des Repositorys.

### Fotoimport im Dateisystem
`StagingArea`, `FileImageFactsInspector`, `Sha256ImageHasher` und `FilePhotoStorage` setzen die
Importports um und teilen sich eine `StagingArea`, damit Prüfung, Hash und Ablage dieselbe Kopie lesen.

- **Snapshot:** nur lokale Dateien (`file:`-URI); beim Kopieren wird die Größengrenze geprüft.
  Bei Überschreitung oder Fehler bleibt keine Teilkopie zurück. `removeLeftovers()` ist beim
  Anwendungsstart aufzurufen und entfernt Reste früherer Läufe (ADR-003).
- **Formaterkennung:** nach Inhalt, nicht nach Dateiendung. JPEG und PNG über die Dateisignatur
  und einen lesbaren Bildkopf. SVG muss vollständig wohlgeformtes XML mit Wurzelelement `svg` sein;
  der SAX-Parser des JDK lädt dabei keine externen Entitäten oder DTDs (kein XXE, kein Netzzugriff)
  und begrenzt Entity-Expansionen. Unbekannter oder beschädigter Inhalt liefert kein Format;
  `ImportPolicy` lehnt ihn ab.
- **Ablage:** Original und Vorschau werden jeweils über temporäre Datei und atomares Umbenennen
  geschrieben. Scheitert die Vorschau, wird auch das Original entfernt (keine halbe Ablage).
  Große Bilder werden für die Vorschau mit Subsampling gelesen.
- **Aufnahmedatum:** Importzeitpunkt. Das entspricht A-05/AK-05.3 („zuletzt importierte zuerst“).
- **SVG:** wird unverändert gespeichert. Apache Batik rendert zusätzlich eine PNG-Vorschau
  mit einer auf 320 px begrenzten Kante. Rendering und Validierung verwenden einen sicheren
  XML-Parser; externe Ressourcen und Skripte sind deaktiviert.
- **Seiten und Vorschauen:** `loadPage` sortiert über `Album.sort` in einer nicht gespeicherten
  Arbeitskopie (Regel bleibt in der Domäne) und schneidet die Seite aus. `readPreview` liefert nur
  Vorschauen, die laut `album.json` zum angefragten Album gehören.
- **Papierkorb:** `moveToTrash` und `movePhotoToTrash` delegieren an `FileTrashStorage` (siehe unten).

### Papierkorb und Wiederanlauf (ADR-003)
`FileTrashStorage` setzt `TrashStorage` um und führt die Papierkorb-Verschiebungen für `FilePhotoStorage` aus.

1. Alle Originale und Vorschauen nach `trash/<entryId>/files/` kopieren und byteweise mit dem Original
   vergleichen. Vorher wird der freie Speicher geprüft.
2. `manifest.json` atomar schreiben. Das ist der Commit; ab hier gilt die Verschiebung als erfolgreich.
3. Erst danach die Originale entfernen. Scheitert das, liefert der Port `TrashResult(cleanupPending = true)`.

Scheitert Schritt 1 oder 2, wird das Eintragsverzeichnis verworfen, alle Originale bleiben vorhanden
und der Port meldet `StorageError`; die Anwendungsservices setzen dann den aktiven Zustand zurück.
Ein Eintragsverzeichnis ohne Manifest übernimmt die Rolle des Journals aus ADR-003.

Beim Entfernen eines einzelnen Fotos steht das Foto nach dem Speichern nicht mehr im Album. Damit ein
Absturz zwischen Speichern und Commit nichts verliert, schreibt `removePhoto` vorher über
`PhotoStorage.recordPhotoRemoval` das Journal `trash-journal/<photoId>.json` mit den Fotometadaten.
Nach dem Commit wird es gelöscht. Scheitert das Verschieben, bleibt es für den Wiederanlauf stehen.

`recover()` ist beim Start vor Freigabe der Oberfläche aufzurufen:

| Zustand nach Absturz | Wiederanlauf |
|---|---|
| Eintrag ohne Manifest (vor Commit) | Verzeichnis verwerfen; Originale sind vollständig |
| Album gelöscht gespeichert, aber kein Album-Eintrag | Verschiebung in den Papierkorb fortsetzen |
| Journal einer Fotoentfernung, Foto steht noch im Album (Absturz vor dem Speichern oder nach erfolgreichem Rollback) | Journal verwerfen; Foto bleibt aktiv |
| Journal einer Fotoentfernung, Foto fehlt im Album, kein Eintrag | Verschiebung mit den Metadaten aus dem Journal abschließen, dann Journal löschen |
| Journal einer Fotoentfernung, Eintrag mit Manifest vorhanden | Journal löschen |
| Eintrag mit Manifest, Originale noch vorhanden | Originale entfernen, sofern kein aktives Album sie referenziert |

`copyForRestore` kopiert die Dateien geprüft zurück; der Eintrag bleibt erhalten, bis der Aufrufer
nach dem Speichern der aktiven Metadaten `purge` aufruft. `purge` entfernt den Eintrag endgültig;
bei einem Album-Eintrag zuerst die noch als gelöscht gespeicherte `album.json`, damit der
Wiederanlauf das Album nicht erneut in den Papierkorb legt.
Dateien, die ein aktives Album referenziert, werden nie gelöscht. Die Aufbewahrungsdauer
(30 Tage, GR-07) wird beim Erzeugen übergeben und als `expiresAt` gespeichert.


## Gemeinsam genutzte Fotos (CR-1)

Albumzuordnungen verweisen über dieselbe Foto-ID auf ein Original und seine Vorschau.
Gemeinsame Metadaten liegen atomar in `shared-photos/<photoId>.json`; beim Lesen eines
Albums werden sie anhand von ID, Hash und Referenzen zugeordnet. Album- und Papierkorboperationen
mit Fotodaten verwenden eine gemeinsame Prozess- und Dateisperre. Papierkorbeinträge geteilter
Fotos schützen die bestehenden Dateien bis zum letzten Verweis. Siehe [ADR-006](docs/adr/ADR-006-geteilte-fotos.md).
