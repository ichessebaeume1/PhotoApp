# Photo Album

Gruppenprojekt *Software Engineering II.1* an der DHBW Heilbronn (WS 2026/27). Ziel ist eine lokale Desktop-Anwendung zur Verwaltung digitaler Fotoalben. In den Anforderungen heißt ein Album **Core** und ein Foto **Memory**.

## Schnellstart

Installiere Git und ein Java-21-JDK. Prüfe die Java-Version mit `java -version` und setze `JAVA_HOME` bei Bedarf auf das JDK-Verzeichnis. Maven ist über den Wrapper verfügbar.

```bash
git clone https://github.com/ichessebaeume1/PhotoApp.git
cd PhotoApp
```

| Aktion | macOS / Linux | Windows (PowerShell) |
|---|---|---|
| Bauen | `./mvnw clean compile` | `.\mvnw.cmd clean compile` |
| Tests und Coverage | `./mvnw clean test` | `.\mvnw.cmd clean test` |
| Voller Build wie in der CI | `./mvnw clean verify` | `.\mvnw.cmd clean verify` |
| Anwendung starten | `./mvnw compile exec:java` | `.\mvnw.cmd compile exec:java` |

Der JaCoCo-Bericht liegt unter `target/site/jacoco/index.html`. In der IDE lässt sich die `pom.xml` als Maven-Projekt mit Java 21 öffnen.

## Implementierungsstand
vom 04.12.2026

Beim Start öffnet sich die Swing-Benutzeroberfläche. Die Anwendung speichert Daten unter
`~/.photo-album` und führt Snapshot-Bereinigung sowie Papierkorb-Wiederanlauf vor der
Freigabe der Oberfläche aus. In Umgebungen ohne grafische Oberfläche gibt die Anwendung eine
Meldung aus.

Über die Oberfläche können Alben erstellt, angezeigt, umbenannt, beschrieben und gelöscht
werden. Fotos können einzeln oder mehrfach aus lokalen Dateien importiert, angezeigt,
metadatenmäßig bearbeitet und entfernt werden. Fachliche Fehler werden als verständliche
Dialogmeldungen dargestellt, ohne einen Stacktrace auszugeben.

`Album` und `Photo` erzwingen die fachlichen Regeln; das Album versioniert erfolgreiche
Zustandsänderungen. Die Anwendungsservices implementieren Albumverwaltung, Fotoimport,
Vorschauzugriff, Metadatenänderungen sowie das Entfernen und Löschen über die Ports.
`FileAlbumRepository` speichert Alben als JSON im lokalen Dateisystem; Fotos werden mit
Formaterkennung, SHA-256 und Vorschaubildern unverändert abgelegt
([Speicherformat](ARCHITECTURE.md#7-speicherformat-der-albummetadaten)). Der Papierkorb im
Dateisystem kopiert vor dem Löschen, prüft die Kopien und setzt nach einem Absturz beim Start
fort. Die Wiederherstellungsanwendungslogik für UC-08 ist noch nicht vollständig umgesetzt.


Der Prüfungsumfang umfasst Windows, macOS und Linux. Auf diesen Plattformen führt die CI den Maven-Build mit Java 21 aus. Cloud, Web, Mobile und Videos liegen außerhalb des aktuellen Prüfungsumfangs.

| Pfad | Inhalt |
|---|---|
| `src/main/java/de/dhbw/photoalbum/domain` | Domänenklassen und fachliche Regeln für Alben, Fotos und Import |
| `src/main/java/de/dhbw/photoalbum/application` | Anwendungsfälle, Ports, DTOs und Services |
| `src/main/java/de/dhbw/photoalbum/ui` | Swing-Platzhalter in `Main` |
| `src/main/java/de/dhbw/photoalbum/infrastructure` | Dateisystem-Adapter für Alben, Fotoimport, Hash, Vorschauen und Papierkorb |
| `src/test/java` | Domänen- und Anwendungsservicetests mit In-Memory-Stubs, Integrationstests der Infrastruktur mit `@TempDir` |
| `docs/` | Architekturentscheidungen, UML-Diagramme und Entwurfsdetails |

## Projektdokumentation

- [Anforderungen](REQUIREMENTS.md) und [Architektur mit Stand des Entwurfs](ARCHITECTURE.md#6-stand-und-offene-entscheidungen)
- [Testkonzept](TESTING.md), [Risikoanalyse](RISK_ANALYSIS.md) und [Änderungsanträge](CHANGE_REQUEST.md)
- [KI-Nutzung](AI_USAGE.md), [Agentenregeln](AGENTS.md) und [Changelog](CHANGELOG.md)

## Git-Workflow

Änderungen beginnen mit einem Issue und einem eigenen Branch. Commits folgen Conventional Commits mit Issue-ID, zum Beispiel `docs(#4): update project documentation`. Der Pull Request geht gegen `main` und benötigt eine grüne CI sowie die Freigabe eines anderen Teammitglieds. KI-unterstützte PRs erhalten das Label `ai-assisted` und einen Eintrag im KI-Protokoll.
