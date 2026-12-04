# ADR-003 – Fehler, Schreibreihenfolge und Wiederanlauf
Status: vorgeschlagen für Teamreview · Datum: 2026-11-16

## Kontext
Dateien und JSON sind keine gemeinsame Transaktion. Ein einfaches Zurückverschieben nach
einem Teilfehler reicht nicht: Es kann selbst fehlschlagen. Ein Absturz kann jeden Schritt treffen.

## Entscheidung
Anwendungsfälle liefern benannte Fehler (ValidationError, DuplicatePhoto, AlbumFull,
StorageError, PersistenceError, VersionConflict), UI übersetzt sie in höchstens 50 Wörter.
Repository liefert getrennte Arbeitskopien. Pro Album wird eine Operation serialisiert, auch
gegen andere lokale Prozesse (Sperre). Bei ungeklärtem Recovery wird das Album gesperrt.
Technische Details gehen ins lokale Log, keine privaten Pfade in Nutzermeldungen.

### Foto hinzufügen
1. Den von der UI übergebenen Fototitel vor dem Staging in der Domäne prüfen: außen trimmen,
   nach NFC normalisieren und 1–100 Unicode-Codepoints verlangen (GR-05, A-01).
   Bei `ValidationError` keine Staging-Datei erzeugen.
2. Begrenzten, unveränderlichen Snapshot erzeugen, echten Inhalt prüfen, SHA-256 berechnen.
3. Albumregeln prüfen, neue Foto-ID vergeben, geprüften Titel weitergeben und Kopie unter
   dieser ID ablegen.
4. Arbeitskopie ändern und JSON atomar speichern. Dies ist der fachliche Commit.
5. Wenn Schritt 4 scheitert: neue Ablage löschen; scheitert das auch, bleibt nur eine verwaiste
Datei. Das bisher gespeicherte Album bleibt gültig. `discardStage` ist idempotent, scheitert
nicht nach außen; Staging-Reste werden beim nächsten Start erneut entfernt.
Keine automatische Löschung erreichbarer Originale. Journal und gespeicherte Referenzen
entscheiden bei Startbereinigung, nicht das Alter der Datei allein.

### Album löschen
`requestDeletion` liefert Summary inklusive Version und Anzahl, schreibt nichts.
`confirmDeletion` hält die Albumsperre vom Laden der Arbeitskopie bis zum atomaren Speichern.
Es ruft `Album.markAsDeleted(at, expectedVersion)` auf. Album ist alleiniger Eigentümer der
fachlichen Versionsprüfung: Bei `expectedVersion != version()` wirft es `VersionConflict`,
ohne Zustand oder Version zu ändern. Bei Übereinstimmung setzt es `deletedAt` und erhöht die
Version monoton. Erst danach wird der Löschstatus gespeichert; bei Speicherfehler keine
Dateibewegung. `AlbumRepository.save(album)` persistiert atomar, entscheidet aber selbst nicht
über die Bestätigungsversion. Die UI lädt nach `VersionConflict` eine frische Vorschau und
verlangt eine neue Bestätigung.
Album erhöht seine Version bei jeder erfolgreichen Zustandsänderung, einschließlich Hinzufügen
und Entfernen von Fotos, Umbenennen, enthaltenen Fotometadaten, Löschen und Wiederherstellen.
Das Zurücksetzen des aktiven Status nach einem Storage-Fehler ist ebenfalls eine Zustandsänderung
und erhöht die Version weiterhin monoton.
`moveToTrash` ist eine logische Verschiebung mit folgendem Vertrag:
- Vor Beginn Journal mit Operation-ID und Albumversion dauerhaft schreiben.
- Alle Dateien in ein separates Trash-Verzeichnis **kopieren**, Integrität prüfen;
  vor Commit keine aktive Originaldatei entfernen.
- Trash-Manifest und Commit-Markierung dauerhaft schreiben. Ab jetzt gilt die Bewegung
  als erfolgreich; Entfernen der Originale ist wiederholbare Nachbereinigung.
- Fehler vor Commit: Originale vollständig; StorageError auslösen. Use Case setzt Status
  in Arbeitskopie zurück und speichert ihn. Auch bei Teilkopien bleiben alle Originale vorhanden.
- Fehler nach Commit: keine fehlgeschlagene Bewegung melden und keinen Status-Rollback
  versuchen; Trash ist vollständig, nur Bereinigung offen. Erfolg liefert
  `TrashResult(cleanupPending)`, damit die Rückgabe des Ports den Bereinigungsstatus ausdrückt.
- Rollback-Speichern scheitert: Album bleibt gelöscht markiert, Originale vollständig,
  Recovery erforderlich. UI meldet „Löschen nicht abgeschlossen. Dateien bleiben erhalten.
  Bitte starte die App neu.“ Kein Erfolg und keine automatische Endlöschung.

| Absturzpunkt | Persistenter Zustand | Wiederanlauf vor UI-Freigabe |
|---|---|---|
| vor Löschstatus | aktiv, Originale vollständig | unverändert öffnen |
| nach Status, vor Trash-Commit | gelöscht, Originale vollständig, evtl. Teilkopien | Move idempotent fortsetzen; bei Fehler gesperrt lassen |
| nach Trash-Commit | gelöscht, Trash vollständig, evtl. Originalduplikate | Originalduplikate bereinigen |
| nach erfolgreichem Status-Rollback | aktiv, Originale vollständig | uncommittete Teilkopien anhand Journal entfernen |
| nach fehlgeschlagenem Rollback | gelöscht, Originale vollständig | Journal auswerten, fortsetzen, keine Originale löschen |

Einmalige Operation-IDs und commit-Markierungen machen Wiederholungen erkennbar. Ein falsches
„aktiv, Originale fehlen“ darf nicht entstehen. Betriebssystem-/Hardware-Dauerhaftigkeit bleibt
eine technische Grenze; in Block 4 sind Flush/Atomic-Move und Recovery mit Fehlerinjektion zu testen.
Endgültiges Löschen ist ein **eigener**, erneut bestätigter Anwendungsfall; keine automatische
Papierkorbleerung ohne geklärte Aufbewahrung. Entfernen einzelner Fotos soll dieselbe
Copy-before-delete-Regel nutzen.

**Umsetzung (#22):** `FileTrashStorage`. Das Eintragsverzeichnis `trash/<entryId>/` ohne `manifest.json`
dient als Journal (die Operation-ID ist die Eintrags-ID); das atomare Schreiben von `manifest.json` ist der
Commit. Die Albumversion wird nicht gesondert journalisiert, weil der Wiederanlauf nur den Löschstatus und
das Vorhandensein eines Manifests auswertet. Beim Entfernen eines einzelnen Fotos steht das Foto nach dem
Speichern nicht mehr im Album; deshalb schreibt `PhotoStorage.recordPhotoRemoval` vor dem Speichern ein
Journal mit den Fotometadaten (`trash-journal/<photoId>.json`). Der Wiederanlauf schließt die Verschiebung
ab, wenn das Foto im gespeicherten Album fehlt, und verwirft das Journal sonst (Review zu PR #27).
Details: ARCHITECTURE.md, Abschnitt 7.

## Verworfene Alternative
Erst Dateien verschieben, danach JSON speichern: bei Fehlern kann ein aktives Album auf
fehlende Dateien zeigen. Bloßes Zurücksetzen von deletedAt nach teilweise destruktivem Move
löst das Problem nicht. Eine verteilte Transaktionsinfrastruktur wäre unverhältnismäßig.

## Konsequenzen
Temporär doppelter Platzbedarf und Journal-/Recovery-Aufwand. Vorher freien Speicher prüfen;
bei Platzmangel vor dem Commit abbrechen. Bewusst Vorrang für Erhalt aller Fotos statt
sofortiger Platzfreigabe. Bestätigung allein garantiert keine crashfeste Dateioperation.
