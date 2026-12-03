# Issue #10 – Block 5 & 6: Tests einbauen

## Arbeitsauftrag

Testnachweise für Block 5 nach Issue #10. Vorgabe der nutzenden Person: „Kannst du dann das andere
Issue jetzt schon machen?“ (Rahmen: Uni-Projekt, sinnvoll für diesen Kontext.) Aufgebaut auf dem
Stand von PR #27 (#22).

## Verwendeter Kontext

`AGENTS.md`, `REQUIREMENTS.md` (Akzeptanzkriterien, A-01, A-05, A-06, A-07, A-08), `TESTING.md`,
ADR-003, ADR-004, `docs/design/KI.md`, `ARCHITECTURE.md`, die vorhandenen Tests und der JaCoCo-Bericht.

## Vorgaben aus dem Issue

- mindestens 10 Unit-Tests mit Normal-, Fehler- und Grenzfällen; Fehlerfälle prüfen den
  unveränderten Zustand
- mindestens 2 Integrationstests mit echter Dateisystem-Infrastruktur
- mindestens ein, besser zwei dokumentierte Black-Box-Verfahren mit Zuordnung zu Testmethoden
- Rückverfolgbarkeit Akzeptanzkriterium → Verfahren → Testmethode
- Coverage je Schicht mit Interpretation
- Usability-Testprotokoll, Security-Tests für Dateieingaben, Performance-Messung für eine NFA
- Regressionstests für Change Request und Refactoring
- Eval-Set für die (nur entworfene) KI-Funktion

## Ergebnisgrenze

Keine Produktänderungen. Gefundene Schwächen (Vorschauabruf bei großen Alben) werden dokumentiert
und als eigenes Issue vorgeschlagen. Der Usability-Test wird nach der Oberfläche (#23) durchgeführt,
die Change-Request-Tests mit Block 6 (#11/#12). Das Tag `block-5` setzt das Team nach dem Merge.
