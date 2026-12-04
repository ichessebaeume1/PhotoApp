# Issue #23 – Benutzeroberfläche und Release-Verdrahtung

## Auftrag
Die vorhandene Swing-Platzhalteroberfläche als zweckmäßige Desktop-Benutzeroberfläche
umsetzen. Alle Pflichtfunktionen für Album- und Fotoverwaltung müssen über die Use-Case-
Schnittstellen bedient werden. Die Einstiegsklasse muss die Dateisystem-Adapter, Services und
UI verdrahten. README und Changelog müssen auf den aktuellen Stand gebracht werden.

## Randbedingungen
- Keine Geschäftslogik und kein direkter Dateisystemzugriff in der UI.
- Fachliche Exceptions als verständliche Fehlermeldungen anzeigen.
- Keine Commits, Tags oder GitHub-Aktionen ausführen.
- Lokale Maven-Tests mit Java 21 vollständig grün halten.

## Umsetzung
Die Swing-Oberfläche zeigt Alben und Fotos, unterstützt Album erstellen, umbenennen,
beschreiben, löschen und Fotos importieren, bearbeiten sowie entfernen. Beim Start werden
lokale Daten unter dem Benutzerprofil verwendet; Staging-Reste und Papierkorb-Wiederanlauf
werden ausgeführt.
