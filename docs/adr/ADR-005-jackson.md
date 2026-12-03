# ADR-005 – Jackson als JSON-Bibliothek
Status: vorgeschlagen für Teamreview · Datum: 2026-12-03

## Kontext
ADR-002 legt JSON für die Albummetadaten fest und verschiebt die Wahl der Bibliothek auf
Block 4. Java 21 enthält keinen JSON-Parser. Benötigt werden Lesen und Schreiben verschachtelter
Fotolisten, eine klare Fehlermeldung bei beschädigten Dateien und ein Build ohne manuelle
Schritte auf Windows, macOS und Linux.

## Entscheidung
`com.fasterxml.jackson.core:jackson-databind` (Version in `pom.xml`) als einzige neue
Laufzeitabhängigkeit. Jackson wird nur in `infrastructure` verwendet; Domäne und Anwendung
bleiben frei davon. Abgebildet werden eigene Dokument-Records (`AlbumDocument`), nicht die
Domänenklassen selbst. Zeitpunkte werden als ISO-8601-Text gespeichert, daher ist kein
Zusatzmodul für `java.time` nötig. Fehlende oder `null`-Pflichtfelder gelten als beschädigt.

## Verworfene Alternativen
Gson: ebenfalls geeignet und kleiner, setzt fehlende Felder aber stillschweigend auf `null`
bzw. `0`. Eine beschädigte Datei würde so leichter unbemerkt eingelesen; die strenge Prüfung
müsste von Hand ergänzt werden.
Eigener JSON-Parser: keine Abhängigkeit, aber zusätzlicher fehleranfälliger Code ohne
fachlichen Mehrwert, der selbst getestet und gewartet werden müsste.

## Konsequenzen
Drei zusätzliche JAR-Dateien (databind, core, annotations) werden von Maven Central geladen;
die CI braucht dafür keine Anpassung. Versionsupdates von Jackson sind wie jede Abhängigkeit
zu pflegen. Ein Wechsel der Bibliothek betrifft nur `FileAlbumRepository` und `AlbumDocument`.
