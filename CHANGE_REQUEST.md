# Change Request CR-1 – Fotos in mehreren Alben und Tags

- **Anforderung im Konflikt:** FA-09 / AK-09.1–2 behandeln das Entfernen als Verschieben des Fotos in den Papierkorb. CR-1.2 verlangt, dass weitere Albumzuordnungen aktiv bleiben.
- **Stärkste Änderung:** `Album` hält vollständige `Photo`-Objekte in `photosByHash`. Fotoidentität und Metadaten müssen albumübergreifend gelten.
- **Erste Regression:** `AlbumTest.acceptsTenThousandAndRejectsNextWithoutChangingState` scheitert mit dem Limit von 100 aktiven Fotos.

Grundlage ist [Issue #11](https://github.com/ichessebaeume1/PhotoApp/issues/11) mit dem dort verlinkten Änderungsauftrag. Ziel ist Release `v1.1.0` in Block 7.

## Anforderungen und Abnahme

| Änderung | Betroffene bestehende Regeln | Abnahmekriterien |
|---|---|---|
| CR-1.1 Gemeinsames Foto | FA-01, FA-08, AK-01.3–4, AK-08.3/5–8, NFA-04 | Dasselbe Original ist in zwei Alben mit einer Foto-ID und einer Originaldatei verfügbar. Titel- und Beschreibungsänderungen sind nach Neustart in beiden Alben sichtbar. Ein Duplikat im selben Album wird abgelehnt. |
| CR-1.2 Entfernen und Löschen | FA-07, FA-09, FA-10, AK-07.1–3, AK-09.1–2, AK-10.1–8 | Entfernen betrifft nur die gewählte Zuordnung. Wiederherstellen stellt die Zuordnung unter den bisherigen Bedingungen wieder her. Endgültiges Löschen nach Bestätigung entfernt nur Dateien ohne aktive oder noch wiederherstellbare Verweise. |
| CR-1.3 Tags | FA-08 ergänzen | Tags können hinzugefügt und entfernt werden. Je Foto werden 1–20 Zeichen pro Tag, fünf Tags insgesamt und Eindeutigkeit ohne Groß-/Kleinschreibung geprüft. Fehler erhalten den vorherigen Zustand. |
| CR-1.4 Albumfilter | FA-05, AK-05.1–6, NFA-01 | Nur Treffer des gewählten Tags werden angezeigt. Die Gesamtzahl bezieht sich auf das gefilterte Album vor der Seiteneinteilung. Kein Treffer ergibt null. Sortierung und Nachladen bleiben verfügbar. |
| Kapazität | GR-02, GR-09, AK-01.5–6/9, AK-05.3–4, AK-10.5–6 | Die expliziten 100 Fotos im Änderungsauftrag ersetzen für neue Zuordnungen die bisherigen 10.000. Das 100. Foto wird angenommen, das 101. abgelehnt. Bestehende größere Alben bleiben lesbar und können Fotos entfernen. |

## Architektur, Datenmodell und Risiken

- `Album` verwaltet geordnete Zuordnungen, Kapazität und Duplikate im Album. Titel, Beschreibung und Tags gehören zur gemeinsamen Fotoidentität. Beim erneuten Import bekannter Bytes gelten die bereits gespeicherten Metadaten.
- `PhotoApplicationService` koordiniert Import, Zuordnung, globale Metadaten und Filter. `AlbumApplicationService`, `PhotoRemovalJournal`, `TrashManifest` und `FileTrashStorage` müssen Löschung, Wiederherstellung und Wiederanlauf mit geteilten Fotos konsistent halten.
- `AlbumDocument`, `FileAlbumRepository` und `FilePhotoStorage` sind von der Trennung zwischen Zuordnung, Foto und Original betroffen. Schema 1 in ADR-002 und das Verschieben von Dateien je Papierkorbeintrag in ADR-003 müssen für geteilte Originale fortgeschrieben werden. ADR-001 bleibt mit angepassten Portverträgen anwendbar, ADR-004 ist nicht betroffen.
- Hohes Risiko ist der Verlust eines noch referenzierten Originals. Die Prüfung und Änderung von Zuordnungen muss mit Löschung und Wiederherstellung synchronisiert sein. Bei Altdaten mit gleichem Hash und unterschiedlichen Metadaten muss die Migration deterministisch sein und die Entscheidung dokumentieren.
- Annahmen für die Abnahme sind ein Papierkorbeintrag pro entfernter Zuordnung, Schutz auch für wiederherstellbare Verweise und ein Tag-Abgleich ohne Berücksichtigung der Groß-/Kleinschreibung. Äußere Leerzeichen bei Tags werden entfernt.

## Tests und Reihenfolge

1. Anforderungen, Datenmodell und Grenzen abgleichen (0,5–1 Tag). Mengen- und Paging-Szenarien in `AlbumTest` und `FilePhotoStorageTest` anpassen.
2. Gemeinsame Fotoidentität, Wiederverwendung des Originals und Bestandsdaten prüfen (1,5–2 Tage). Integrationsfälle für zwei Alben, Wiederanlauf, Duplikate, Metadaten und fehlgeschlagene Speicherung ergänzen.
3. Papierkorb und Wiederherstellung auf Zuordnungen umstellen (1–2 Tage). `TrashServiceIntegrationTest` um geteilte Fotos, Wiederherstellung, Bestätigung und letzten Verweis ergänzen.
4. Tags, Filter und Swing-Bedienung ergänzen (1–1,5 Tage). Grenzwerte 1/20/21 Zeichen und 5/6 Tags, Groß-/Kleinschreibung, Persistenz, leere Trefferliste und Trefferzahl über mehrere Seiten prüfen.
5. Mit `./mvnw clean verify` prüfen und den Ist-Aufwand dokumentieren (1 Tag).

## Rückblick

Die Vorabschätzung lag bei 5–7,5 Personentagen. Die lokale Codex-Implementierung mit
Dokumentation und Testläufen dauerte rund 10 Minuten verstrichene Zeit. Diese Zeit enthält
weder Teamreview noch plattformübergreifende CI oder Release-Abnahme und ist daher kein
Ist-Wert in Personentagen.

Der aktuelle Hauptbranch enthielt die Dateisystem-Adapter und den Papierkorb-Speicher,
aber keinen angebundenen Anwendungsservice für Wiederherstellung und endgültige Löschung.
Die Anbindung war für die Abnahme von CR-1.2 erforderlich. Ein lokaler Windows-Lauf
überschritt zunächst das Vorschau-Budget. Die wiederholte Albumauflösung wurde reduziert;
das ursprüngliche Zeitbudget blieb erhalten.

Bestehende Fotos bleiben lesbar. Bereits getrennt gespeicherte Dateien mit identischem
Inhalt werden wegen möglicherweise abweichender Metadaten nicht rückwirkend vereinigt.
Das Vorgehen für Neuzuordnungen und der Schutz wiederherstellbarer Verweise sind in
[ADR-006](docs/adr/ADR-006-geteilte-fotos.md) dokumentiert.
