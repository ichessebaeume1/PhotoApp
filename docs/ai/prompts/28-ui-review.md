# PR #28 – UI Review-Kommentare

## Auftrag
Die fünf offenen Review-Kommentare zur Swing-Oberfläche umsetzen: blockierende UI-Aufrufe
vermeiden, Foto-Seiten und Sortierauswahl gemäß GR-11 unterstützen, SVG-Vorschauen anzeigen,
den eingegebenen Titel auch für Mehrfachimporte verwenden und beim Scrollen weitere Fotos laden.

## Randbedingungen
- UI bleibt auf den Use-Case-Schnittstellen; Dateisystemzugriffe bleiben in der Infrastruktur.
- SVG-Rendering darf keine Skripte oder externen Ressourcen ausführen/laden.
- Keine Commits, Pushes oder Änderungen an GitHub-Review-Threads vornehmen.

## Umsetzung
Use-Case-Aufrufe und Vorschaulesen laufen mit SwingWorker außerhalb des EDT. Die UI lädt zuerst
100 Fotos und danach 50er-Seiten beim Scrollen, bietet neueste/alphabetische Sortierung, rendert
SVGs über eine sichere PNG-Vorschau und übernimmt den eingegebenen Titel für alle gewählten Dateien.
