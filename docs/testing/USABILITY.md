# Usability-Test – Protokoll

Status: **Vorlage, noch nicht durchgeführt.** Die Oberfläche (#23, PR #28) ist auf `main`; der Test kann durchgeführt werden. Ergebnisse
werden erst nach der Durchführung eingetragen; geschätzte oder erfundene Werte sind nicht zulässig.

## Ziel

Prüfen, ob Personen ohne Vorwissen die Kernaufgaben ohne Hilfe lösen und die Fehlermeldungen
verstehen. Ergänzt die automatischen Tests um Akzeptanzkriterien, die nur in der Oberfläche
prüfbar sind (AK-02.1, AK-03.1 „kein Core gewählt“, AK-05.6, AK-07.1, AK-07.3, AK-NFA-02.1).

## Aufbau

- **Teilnehmende:** 3–5 Personen, die nicht am Projekt mitarbeiten (z. B. Kommiliton:innen).
- **Rollen:** eine Person moderiert, eine protokolliert. Die Moderation hilft nur, wenn eine Aufgabe
  sonst abgebrochen würde; das zählt als „mit Hilfe“.
- **Methode:** Thinking aloud. Teilnehmende sprechen aus, was sie denken und erwarten.
- **Umgebung:** aktueller Stand von `main`, `./mvnw exec:java`, leeres Datenverzeichnis.
  Testbilder (JPG, PNG, SVG, eine Textdatei `notizen.png`, eine Datei über 50 MB) liegen in einem
  Ordner auf dem Desktop.
- **Dauer:** etwa 20 Minuten pro Person.

## Aufgaben

| Nr. | Aufgabe für die Teilnehmenden | Erwartetes Ergebnis | Bezug |
|---|---|---|---|
| T1 | Lege ein Album „Urlaub 2026“ an. | Album sichtbar | FA-04 |
| T2 | Füge drei Fotos aus dem Ordner hinzu und gib ihnen Titel. | drei Fotos mit Titel | FA-01 |
| T3 | Füge `notizen.png` hinzu. | verständliche Ablehnung | AK-01.10, AK-NFA-02.1 |
| T4 | Füge die große Datei hinzu. | Hinweis auf die Größengrenze | AK-01.8, AK-NFA-02.1 |
| T5 | Wähle Dateien aus und schließe den Dialog ohne Import. | nichts geändert | AK-02.1 |
| T6 | Benenne das Album in „Sommer“ um und ergänze eine Beschreibung. | Name und Beschreibung geändert | FA-06, FA-08 |
| T7 | Sortiere die Fotos alphabetisch und danach eigene Reihenfolge per Drag-and-drop. | Reihenfolge wie gewählt | AK-05.5, AK-05.6 |
| T8 | Entferne ein Foto. Wo ist es jetzt? | Foto im Papierkorb gefunden | FA-09 |
| T9 | Lösche das Album, brich die Sicherheitsabfrage einmal ab und bestätige dann. | Abbruch ändert nichts, danach Album im Papierkorb | AK-07.1, AK-07.3 |

## Messgrößen

| Messgröße | Erhebung | Zielwert |
|---|---|---|
| Erfolgsquote | Aufgabe ohne Hilfe gelöst (ja/mit Hilfe/nein) | ≥ 80 % der Aufgaben ohne Hilfe |
| Bearbeitungszeit | Stoppuhr je Aufgabe | nur zum Vergleich zwischen Personen |
| Fehler | falsche Klicks, Umwege, Abbrüche | protokollieren |
| Verständlichkeit der Fehlermeldungen | T3 und T4: Person erklärt in eigenen Worten den Grund | Grund richtig genannt |
| Meldungslänge (AK-NFA-02.1) | Wörter der angezeigten Meldung zählen | ≤ 50 Wörter |
| Zufriedenheit | System Usability Scale (SUS), 10 Fragen am Ende | ≥ 68 Punkte |

## Protokoll je Person

Kopieren und für jede Person ausfüllen.

| Feld | Eintrag |
|---|---|
| Person (Kürzel), Datum, Commit | … |
| Betriebssystem | … |

| Aufgabe | gelöst (ja / mit Hilfe / nein) | Zeit | Beobachtungen und Zitate |
|---|---|---|---|
| T1 | | | |
| T2 | | | |
| T3 | | | |
| T4 | | | |
| T5 | | | |
| T6 | | | |
| T7 | | | |
| T8 | | | |
| T9 | | | |

SUS-Punktzahl: …

## Auswertung

| Befund | betroffene Aufgaben | Schwere (hoch / mittel / gering) | Maßnahme / Issue |
|---|---|---|---|
| … | | | |
