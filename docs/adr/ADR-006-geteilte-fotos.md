# ADR-006 – Gemeinsame Fotoidentität und Papierkorbverweise

Status: vorgeschlagen für Teamreview · Datum: 2026-12-04

## Kontext

CR-1 benötigt eine gemeinsame Fotoidentität und Metadaten, während bestehende Alben und Papierkorbeinträge lesbar bleiben müssen. Änderungen an mehreren Albumdateien können getrennt fehlschlagen.

## Entscheidung

Bei der ersten gemeinsamen Zuordnung wird die bestehende Foto-ID wiederverwendet und ein zentraler Metadatensatz atomar geschrieben. Die Albumdatei bleibt abwärts lesbar und enthält die geordnete Zuordnung. Gemeinsame Metadaten werden beim Lesen anhand der Foto-ID aufgelöst. Die Ergänzung Tags ist in älteren JSON-Dateien optional und standardmäßig leer. Bestehende getrennte Foto-IDs mit gleichem Hash werden nicht automatisch vereinigt.

Für neue gemeinsame Papierkorbeinträge verbleiben Original und Vorschau in ihrer bestehenden Ablage. Das Manifest enthält die jeweiligen Verweise. Endgültiges Löschen der Dateien setzt voraus, dass weder aktive Alben noch andere Papierkorbeinträge die Dateien referenzieren. Für ungeteilte Fotos gilt weiterhin Copy-before-delete. Ein Schreiblock für den gesamten Fotobestand schützt die Referenzprüfung. Diese Regeln ergänzen ADR-002 und ADR-003.

Der gemeinsame Metadatensatz enthält eine Revision, die bei jeder tatsächlichen Änderung
steigt. Beim Lesen eines Albums wird dessen gespeicherte Version um die Änderungen seit
seinem letzten Speichern erhöht. Beim Speichern werden die aktuellen Fotorevisionen
zusammen mit der Albumversion festgehalten. Dadurch veralten Bearbeitungsstände in allen
betroffenen Alben mit einem einzigen atomaren Schreibvorgang. Ältere JSON-Dateien beginnen
bei Revision 0.

Der Import verwendet einen gefundenen Fotodatensatz nur wieder, wenn Original und eine
gegebenenfalls referenzierte Vorschau lesbar sind. So bleibt ein Import auch möglich, wenn
eine unterbrochene endgültige Löschung nur die Metadaten hinterlassen hat.

## Verworfene Alternative

Metadatenänderungen in jede Album- und Papierkorbdatei schreiben. Ein Abbruch zwischen Schreibvorgängen ließe widersprüchliche Titel, Beschreibungen und Tags zurück und erforderte ein eigenes Transaktionsjournal.
