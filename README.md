# dmn-mako

**English summary:** dmn-mako handles the German electricity market communication (MaKo) for a small electricity supplier: EDIFACT messages (UTILMD, MSCONS, APERAK, CONTRL), supplier switching within 24 hours, deadlines in market working days, meter readings and an exception cockpit. Java 25, Spring Boot 4, Spring Modulith, PostgreSQL, Kafka, Keycloak, Angular. In development: the platform (modules, persistence, security, local stack, CI), a streaming EDIFACT library and the syntax and AHB validation of incoming files with CONTRL and APERAK replies are in place, supplier switching follows.

dmn-mako übernimmt für einen kleinen Stromlieferanten die Marktkommunikation: EDIFACT-Nachrichten lesen, prüfen und schreiben, Lieferantenwechsel in 24 Stunden, Fristen in Werktagen der Marktkommunikation, Messwerte und ein Cockpit für Klärfälle.

## Stand

In Entwicklung. Die Plattform steht, ebenso der Eingang: Eingehende Dateien werden gelesen, gegen MIG und AHB ihrer Formatversion geprüft und mit CONTRL bzw. APERAK beantwortet. Fachliche Endpunkte gibt es noch nicht.

| Bereich | Inhalt | Stand |
| --- | --- | --- |
| Plattform | Module, Persistenz, Sicherheit, lokaler Stack, CI | vorhanden |
| EDIFACT | UTILMD, MSCONS, APERAK und CONTRL lesen und schreiben | vorhanden |
| Prüfung | Syntax- und AHB-Prüfung je Formatversion für 25 Prüfidentifikatoren, CONTRL und APERAK mit Fristen | vorhanden |
| Werktagskalender | Werktage der Marktkommunikation 2025 bis 2027, Fristen in Werktagen | vorhanden |
| Lieferantenwechsel | Anmeldung als neuer, Abmeldung als alter Lieferant, Fristen, Simulator für Netz- und Messstellenbetreiber | geplant |
| Messwerte | Zählerstände und Lastgänge, Plausibilisierung, Ersatzwerte | geplant |
| Klärfall-Cockpit | Angular-Oberfläche für die Sachbearbeitung | geplant |
| Betrieb | Helm-Chart, Dashboards, Tracing, Demo | geplant |

## Schnellstart

Voraussetzungen: JDK 25, Docker mit Compose. Maven muss nicht installiert sein, `./mvnw` lädt Maven 3.10.2.

```sh
./mvnw verify               # bauen und alle Tests, Integrationstests mit Testcontainers
make up                     # PostgreSQL, Kafka, Keycloak, App und Simulator starten
make token USER=sachbearbeitung
make down
```

| Dienst | Adresse |
| --- | --- |
| App | http://localhost:8081/actuator/health |
| Simulator | http://localhost:8082/actuator/health |
| Keycloak | http://localhost:8080 (Realm `mako`) |

Die Testnutzer `sachbearbeitung`, `teamleitung` und `admin` haben das Passwort `nur-lokal-<name>`. Sie und alle Werte in `.env.example` sind nur für den lokalen Start gedacht.

## Aufbau

| Baustein | Aufgabe |
| --- | --- |
| `mako-kalender` | Werktagskalender der Marktkommunikation mit Feiertagsdaten je Jahr, ohne Framework |
| `mako-edifact` | EDIFACT-Bibliothek ohne Framework: streamender Leser, Schreiber, typisierte Sichten, Kennungen mit Prüfziffer |
| `mako-testdaten` | erzeugt gültige Nachrichten für Tests |
| `regeln/` | AHB- und MIG-Regeln je Formatversion als YAML, heute der Stand ab 01.10.2026 |
| `mako-app` | Spring-Boot-Anwendung mit den Modulen `transport`, `edifact`, `pruefung`, `prozesse`, `messwerte`, `klaerfall` und dem technischen Modul `plattform` |
| `mako-simulator` | simulierter Netzbetreiber und Messstellenbetreiber |

```mermaid
graph BT
  edifact --> transport
  pruefung --> edifact
  prozesse --> pruefung
  prozesse --> edifact
  messwerte --> pruefung
  messwerte --> edifact
  klaerfall --> transport
  klaerfall --> edifact
  klaerfall --> pruefung
  klaerfall --> prozesse
  klaerfall --> messwerte
```

Ein Pfeil heißt „hängt ab von“. Eingehende Dateien laufen von `transport` über `edifact` zu `pruefung`, die Module darüber reagieren auf deren Events. Warum die Pfeile so zeigen, steht in [ADR 0002](docs/adr/0002-modularer-monolith.md).

Spring Modulith prüft die Modulgrenzen in einem Test, ArchUnit die Schichten innerhalb der Module. Jedes Modul hat ein eigenes Datenbankschema.

## Teststand

| Ebene | Tests |
| --- | --- |
| Unit und Property (EDIFACT 429, Werktagskalender 118, Testdaten 449, App 547, Simulator 2) | 1 545 |
| Speicher (EDIFACT mit 32 MiB Heap) | 2 |
| Architektur (Spring Modulith, ArchUnit) | 46 |
| Integration (Testcontainers, Spring-Kontext) | 79 |

Zusammen 1 672 Tests. Mutationstests mit PIT: Prüfung 88 %, EDIFACT 96 % getötete Mutanten, die CI verlangt mindestens 80 %.

## Grenzen

Ausdrücklich nicht Teil des Projekts: echter AS4-Versand mit Zertifikaten, Abrechnung (INVOIC, REMADV), Bilanzkreise, Redispatch, Steuerbefehle, Gas, Endkundenportal und Tarife.

Grenzen im heutigen Stand:

- **APERAK 312 ohne Zuordnungsprüfung:** Eine 312 bestätigt die AHB-Prüfung, prüft aber noch nicht, ob der Vorgang bei uns bekannt ist (Z33). Das kommt mit dem Lieferantenwechsel.
- **Fälle ohne automatische Antwort:** Prüfidentifikatoren, die uns als Lieferant erreichen, für die es aber keine Prüfschablone gibt, und Verstöße gegen die Hüllregeln der Allgemeinen Festlegungen werden nicht automatisch beantwortet, sondern landen als Klärfall.
- **Nicht maschinell prüfbar:** Bedingungen, die externe Daten oder fehlende Codelisten brauchen, zählen als „nicht geprüft“ und führen nie zu einem Fehler. Wie viele das je Prüfidentifikator sind, steht in [docs/pruefung/abdeckung.md](docs/pruefung/abdeckung.md).
- **Ein Regelstand:** Produktiv gibt es heute einen Regelstand. Der nächste kommt frühestens mit einer neuen BDEW-Fassung. Dass zwei Stände nebeneinander gelten, belegt ein Test.
- **CONTRL:** Die Regeln stützen sich auf die Konsultationsfassung der CONTRL-MIG 2.0b.
- **Absender:** Den Absender im UNB prüft heute kein Eingangskanal, weil es noch keinen echten Transport gibt. Jeder Kanal muss an die Absender gebunden werden, die über ihn liefern dürfen (ADR 0014).

## Dokumentation

- [Architektur (arc42)](docs/arc42/README.md)
- [Architekturentscheidungen](docs/adr/)
- [Abdeckung der AHB-Prüfung](docs/pruefung/abdeckung.md)

## Lizenz

Alle Rechte vorbehalten. Lesen und lokales Ausführen sind zur Prüfung durch mögliche Arbeit- und Auftraggeber erlaubt, siehe [LICENSE](LICENSE).
