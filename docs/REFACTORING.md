# Refactoring Issue #12

## Auswahl und Ausgangssituation

Der Refactoring-Bereich ist `FileTrashStorage`, der Dateisystem-Papierkorb. Er ist mit dem
Change Request zu gemeinsam genutzten Fotos unmittelbar betroffen: Beim Löschen und
Wiederherstellen müssen Original- und Vorschaudateien anhand ihrer Referenzen geschützt
werden.

Vor der Änderung wurden folgende Quelltext-Messwerte erhoben:

| Messgröße | Vorher |
|---|---:|
| Zeilen in `FileTrashStorage.java` | 496 |
| Methoden | 24 |
| Stellen, die Original- und Vorschaureferenzen einzeln expandieren | 2 |
| Vorkommen der Getter `storageRef()`/`previewRef()` in diesen zwei Stellen | 6 |

Es ist kein Werkzeug für zyklomatische Komplexität im Maven-Build konfiguriert; dafür wird
hier kein geschätzter Wert als Messung ausgegeben. Der nachweisbare Code-Smell ist die
doppelte Abbildung eines Fotos auf seine Datei-Referenzen in `activeReferences()` und
`references(TrashManifest)`.

## Problem und „Grill Me“-Check

**Kritischer Prüf-Prompt vor dem Eingriff:** „Hinterfrage diesen Refactoring-Plan wie ein
strenger Reviewer: Ist der Smell echt und CR-relevant? Kann die Änderung Dateireihenfolge,
Duplikatverhalten, Fehlerverhalten oder Löschschutz verändern? Ist eine größere Aufteilung
der Klasse wirklich gerechtfertigt? Welche bestehenden Tests schützen das Verhalten?“

**Ergebnis der Prüfung:**

- Die Wiederholung ist real: Beide Pfade ergänzen zuerst die Originalreferenz und danach,
  falls vorhanden, die Vorschaureferenz.
- Sie ist für den Change Request relevant: Eine spätere Änderung nur an einem der beiden
  Pfade könnte beim Teilen von Fotos Dateien übersehen oder zu früh entfernen.
- Eine Aufteilung der gesamten Papierkorbklasse wäre für Issue #12 zu breit und brächte
  unnötige Änderungen an Wiederanlauf- und Fehlerpfaden.
- Der begrenzte Eingriff gibt beiden Pfaden denselben Referenz-Expander. Er erhält die
  Reihenfolge und fügt weiterhin jede Referenz hinzu; `Set`-Aufrufer deduplizieren wie
  zuvor, Listen behalten Duplikate wie zuvor.
- Vorhandene Dateisystemtests prüfen Import, Papierkorb, Wiederherstellung und Bereinigung.
  Sie werden nach dem Schritt vollständig ausgeführt; ein zusätzlicher Test für eine
  private, rein mechanische Hilfsmethode würde kein eigenständiges Verhalten absichern.

## Refactoring-Schritt

1. **Referenzabbildung vereinheitlicht:** `addPhotoReferences(...)` ergänzt die
   Originalreferenz und optional die Vorschau. `activeReferences()` und
   `references(TrashManifest)` verwenden denselben Helfer.
   `mvnw clean verify`: **97 Tests erfolgreich**, keine Fehler.

Der Schritt ändert keine fachlichen Regeln, öffentliche APIs, Dateiformate oder
Fehlerbehandlung. Es wurden keine Abhängigkeiten hinzugefügt.

## Ergebnis und Absicherung

| Messgröße | Vorher | Nachher |
|---|---:|---:|
| Zeilen in `FileTrashStorage.java` | 496 | 498 |
| Methoden | 24 | 25 |
| Stellen, die Original- und Vorschaureferenzen expandieren | 2 | 1 |
| Vorkommen der Getter `storageRef()`/`previewRef()` in diesen Stellen | 6 | 4 |

Die kleine Erhöhung von Zeilen- und Methodenzahl ist der Preis für eine einzelne,
wiederverwendete Definition statt duplizierter Regeln. Die Verbesserung ist die
Reduktion der unabhängigen Referenzabbildungen von zwei auf eine; der Zweck ist
Konsistenz, nicht eine künstlich kleinere Klasse.

Die vorhandenen Tests `FileTrashStorageTest` und `TrashServiceIntegrationTest` bleiben
grün. Sie sichern unter anderem byteidentische Wiederherstellung, Löschung nur
unreferenzierter Dateien und Bereinigung nach einem fehlgeschlagenen Datei-Commit ab.
Ein Vorher/Nachher-Vergleich der fachlichen Ausgaben ist durch denselben vollständigen
Testlauf abgesichert.
