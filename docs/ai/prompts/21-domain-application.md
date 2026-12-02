# Issue #21 – Domänenlogik und Anwendungsfälle

## Arbeitsauftrag

Implementiere auf dem Feature-Branch die fachliche Kernlogik aus `REQUIREMENTS.md` und
`ARCHITECTURE.md` für Issue #21. Halte die Abhängigkeitsrichtung ein: `domain` bleibt unabhängig,
`application` verwendet nur `domain` und die Ports aus Issue #20. Infrastruktur und UI bleiben
außerhalb des Scopes.

## Vorgaben

- Setze die Anforderungen an Albumname und -beschreibung, Fototitel und -beschreibung,
  Kapazität, Dateigröße/-formate, SHA-256-Duplikate und Versionierung um.
- Implementiere die Use Cases zum Erstellen, Anzeigen, Umbenennen und Löschen von Alben sowie
  zum Importieren, Anzeigen, Bearbeiten und Entfernen von Fotos.
- Validiere den Fototitel vor dem Staging. Bei Fehlern darf kein Album-/Fotostatus geändert
  werden; fehlgeschlagene Storage-/Persistence-Schritte müssen explizit behandelt werden.
- Verwende benannte fachliche Fehler, halte die Albumsperre bei Änderungen und ergänze
  fokussierte JUnit-5-Tests mit In-Memory-Stubs.
- Aktualisiere Changelog, Implementierungsstand und dieses KI-Nutzungsprotokoll. Kein Commit,
  bevor die Änderungen dem Nutzer berichtet wurden.

## Ergebnisgrenze

Dateisystemadapter, persistente Speicherung und Papierkorb-Wiederherstellung sind nachgelagerte
Arbeiten. Services dürfen diese Funktionen nicht durch lokale oder UI-Abhängigkeiten vorwegnehmen.
