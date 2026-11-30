# Prompt und Arbeitsauftrag – Issue #20 (Vertragsbasis)

Datum: 2026-11-30 · Werkzeug: OpenAI Codex (GPT-6, genaue Modellvariante unbekannt)

## Nutzerauftrag / verwendeter Prompt

> Das ist ein Issue welches mir zugewiesen wurde. Schau es dir an und sag mir wie du das umsetzen würdest.
>
> Außerdem muss ich die KI Nutzung dokumentiern in einer .md die neu angelegt werden muss in "docs/ai/prompts"

> Dann kannst du es gerne so umsetzen, gerne mit kleinkarätigen commits denn es muss noch reviewed werden

Der mitgelieferte Arbeitsauftrag ist [Issue #20](https://github.com/ichessebaeume1/PhotoApp/issues/20). Es fordert eine kompilierbare Vertragsbasis für Domänentypen, fachliche Fehler, Outbound-Ports und Use Cases. Die konkrete Implementierung von Import, Persistenz und Papierkorb ist Gegenstand der Folge-Issues #21 bis #23.

## Verwendeter Kontext

- [ARCHITECTURE.md](../../../ARCHITECTURE.md), [Schnittstellenverträge](../../design/SCHNITTSTELLEN.md), [Klassendiagramm](../../design/klassen.puml) und [offene Entwurfsentscheidungen](../../design/OFFENE_ENTSCHEIDUNGEN.md)
- Bestehende Klassen `Album` und `Photo`, Repository-Regeln aus `AGENTS.md` und die bisherige Dokumentation in `AI_USAGE.md`
- GitHub-Issues #20 und #21 zur Abgrenzung zwischen Vertragsdefinition und Implementierung
- Architekturreview #17, gemergt über PR #18, und [ADR-003](../../adr/ADR-003-fehler.md)

## Arbeitsweise

Codex verglich Architektur und Schnittstellenbeschreibung mit den vorhandenen Java-Klassen. Nach der Freigabe setzte Codex Domäne, Outbound-Ports und Use Cases in getrennten Commits um. Das inzwischen gemergte Architekturreview änderte die Verträge für Importprüfung, Versionsprüfung und UI-Rückgaben und wurde vor Abschluss eingearbeitet. Codex passte die bestehenden Domänentests an und prüfte die Vertragsbasis mit `mvnw.cmd -B clean verify` unter Java 21. Die neuen Schnittstellen für Albumsperre, Vorschauzugriff und Papierkorb sind im Teamreview abzustimmen.
