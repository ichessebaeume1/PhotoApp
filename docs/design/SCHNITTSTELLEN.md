# Schnittstellenverträge und Konsistenz
Das Klassendiagramm enthält alle synchronen Methodenaufrufe der Sequenzdiagramme.
Pfeile mit Ergebnis/Fehler sind Rückgaben, keine aufzurufenden Operationen.
Actor-Pfeile rufen on*-UI-Methoden auf; die UI stellt Ergebnisse mit show*-Methoden dar.
Die Diagramme beschreiben den Zielentwurf. Die Java-Verträge liegen in `application.port` und
`application.usecase`.

| Port | Vertrag |
|---|---|
| AlbumRepository.findById(id) | isolierte Arbeitskopie, Fehler bei unbekannter ID; kein null |
| AlbumRepository.findAll() | List<AlbumSummary> ohne Bildbytes, auch gelöschte Alben ausfiltern |
| AlbumRepository.withAlbumNameLock(operation) | Serialisiert Namensprüfung und -änderung über alle Alben hinweg, auch prozessübergreifend; Sperre bis nach `save` halten |
| AlbumRepository.withAlbumLock(id, operation) | Führt die Operation unter exklusiver Albumsperre aus, auch prozessübergreifend |
| AlbumRepository.save(album) | atomarer JSON-Austausch; Fehler lässt alte Metadaten gültig. Pro Album wird die Sperre vom Laden bis zum Schreiben gehalten. Save prüft keine fachliche Bestätigungsversion. |
| PhotoStorage.stage(source) | begrenzte, unveränderliche Kopie; bei Fehler eigene Teilkopien verwerfen |
| PhotoStorage.store(staged) | neue eindeutige Foto-ID, Ablage- und Vorschaureferenz, kein Überschreiben vorhandener Dateien; bei Fehler keine committed neue Datei |
| PhotoStorage.discardStage(staged) | idempotent, Fehler werden für spätere Bereinigung erfasst, kein Fehler nach außen |
| PhotoStorage.removeStored(stored) | löscht nur noch nicht referenzierte Importdatei; Fehler als Recovery-Aufgabe erfassen |
| PhotoStorage.moveToTrash(albumId) | Vertrag nach ADR-003: vor Commit alle Originale erhalten; nach Commit `TrashResult(cleanupPending)` zurückgeben |
| PhotoStorage.loadPage(albumId, offset, limit) | sortierte PhotoPage ohne Originalbilddaten. PhotoPageRequest prüft Offset ab 0 und Limit von 0 bis 100. Ungültige Werte führen zu ValidationError. Bei Limit 0 ist die Seite leer, hasMore zeigt weitere Fotos ab dem Offset an. |
| PhotoStorage.readPreview(albumId, previewRef) | liest die appverwaltete Vorschau für die UI |
| PhotoStorage.recordPhotoRemoval(albumId, photo) | schreibt vor dem Speichern des Albums dauerhaft ein Journal der Fotoentfernung (ADR-003); der Wiederanlauf schließt die Verschiebung ab oder verwirft das Journal. Fehler als StorageError, Album und Dateien bleiben unverändert (#22). |
| PhotoStorage.movePhotoToTrash(albumId, photo) | Papierkorb-Commit und Bereinigungsstatus für ein einzelnes Foto. Das entfernte Foto wird übergeben, weil es nach dem Speichern nicht mehr im Album steht (#22). |
| TrashStorage | listet Papierkorbeinträge, liefert Fotometadaten und definiert Kopieren für die Wiederherstellung sowie endgültiges Löschen |
| ImageFactsInspector.inspect(staged) | technische Fakten des unveränderlichen Snapshots liefern (`ImageFacts(sizeBytes, detectedFormat)`); bei Lesefehler technischer Fehler |
| ImageHasher.sha256(staged) | SHA-256 gestreamt auf genau demselben Snapshot wie ImageFactsInspector/store |
| DescriptionSuggester.suggest(request) | optional, deaktiviert; vor/nach Guardrails, liefert nur Vorschlag |

AddPhotoCommand bündelt Album-ID, Quellreferenz, Pflichttitel und optionale Beschreibung.
AlbumSummary: id, name, photoCount, version. PhotoView: id, title, previewRef; einziges
Foto-Ergebnis für die UI. TrashResult: cleanupPending. StagedImage: opaker Token; Infrastruktur
löst ihn intern auf einen Pfad auf. StoredPhoto: id, storageRef, previewRef, capturedAt;
toPhoto(hash, title) erzeugt Photo mit den Referenzen und dem vom Use Case geprüften Titel. Die
Domäne trimmt den Titel außen, normalisiert ihn nach NFC und verlangt 1–100 Unicode-Codepoints.
Photo.title() liefert den gespeicherten Titel für PhotoView.
PhotoPage: Liste aus PhotoViews, offset, hasMore. SourceRef enthält eine neutrale, vom Adapter
zu prüfende URI. SuggestionRequest referenziert ein ausdrücklich freigegebenes Foto.

## Geschäftsregeln: eindeutiger Eigentümer
- Album: Name; 10.000; Hash-Eindeutigkeit je Album; aktive/gelöschte Zustandsübergänge;
  Foto-Reihenfolge und Entfernen.
- Photo: ID, Hash, Ablage-/Vorschaureferenz und editierbare Metadaten. `validateAndNormalizeTitle`
  stellt für den Fototitel GR-05 und A-01 sicher (Trim, NFC, 1–100 Unicode-Codepoints).
- Album: Jede erfolgreiche Zustandsänderung erhöht die Version monoton. Enthaltene Fotometadaten
  werden über Album geändert, damit das Album die Version zuverlässig mitführt.
- ImportPolicy: Dateigrenze und erlaubte Formate; `check(ImageFacts)` entscheidet fachlich und
  wirft `ValidationError`. ImageFactsInspector ermittelt nur Größe und tatsächlich erkanntes
  Format. Kein Dateizugriff in der Domäne oder Anwendung.
- Album: `markAsDeleted(at, expectedVersion)` ist alleiniger Besitzer der fachlichen
  Versionsprüfung und wirft `VersionConflict`; bei Erfolg erhöht Album die Version.
- Anwendungsfall: Reihenfolge, Sperre und Fehlerkompensation; keine zweite Limitkonstante oder
  parallele Versionsentscheidung. `save(album)` persistiert atomar, prüft aber keine Bestätigungsversion.
- UI: Eingabe erfassen, Bestätigung einholen, Fehlertexte und Vorschauen anzeigen.
  Sie erhält bei Fotoimport ausschließlich `PhotoView`, nie ein `Photo`-Domänenobjekt.

## Weitere Pflichtfunktionen im Zielentwurf
`ManageAlbumsUseCase`, `ManagePhotosUseCase` und `ManageTrashUseCase` definieren die
zusätzlichen Einstiege für Albumverwaltung, Vorschauen, Metadaten und Papierkorb. Die
Ablaufimplementierung bindet diese Verträge an die Speicherports an.
