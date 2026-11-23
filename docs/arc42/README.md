# dmn-mako Architekturdokumentation (arc42)

Die Kapitel wachsen mit dem System. Was noch nicht beschrieben ist, steht als offen da.

## 1 Einführung und Ziele

dmn-mako übernimmt für einen kleinen Stromlieferanten die Marktkommunikation mit Netzbetreibern und Messstellenbetreibern: EDIFACT-Nachrichten lesen, prüfen und schreiben, Lieferantenwechsel als neuer und als alter Lieferant abwickeln, Fristen in Werktagen der Marktkommunikation überwachen, Messwerte übernehmen und alles, was nicht automatisch geht, als Klärfall vorlegen.

Qualitätsziele, nach Vorrang:

1. **Fachliche Richtigkeit.** Nachrichten, Prüfungen und Fristen entsprechen den BDEW-Vorgaben der jeweiligen Formatversion.
2. **Nachvollziehbarkeit.** Jede Nachricht bleibt unverändert gespeichert, jede Prüfung nennt ihre Regelversion, jede manuelle Aktion hat eine Begründung.
3. **Robustheit gegen Wiederholung.** Doppelt gelieferte Dateien und Events führen nie zu doppelten Vorgängen.
4. **Wartbarkeit.** Module mit geprüften Grenzen, Regeln als Daten statt als Code.

Beteiligte: Sachbearbeitung und Teamleitung (Cockpit), Vertrieb (API), Betrieb (Compose, Helm, Dashboards).

## 2 Randbedingungen

Offen. Kommt mit dem EDIFACT-Parser (Formatversionen, BDEW-Dokumente als Quelle).

## 3 Kontextabgrenzung

```mermaid
graph LR
  Vertrieb[Vertriebssystem] -- REST --> mako[dmn-mako]
  Sachbearbeitung -- Cockpit --> mako
  mako -- UTILMD, CONTRL, APERAK --> NB[Netzbetreiber]
  NB -- UTILMD, CONTRL, APERAK --> mako
  MSB[Messstellenbetreiber] -- MSCONS --> mako
  mako -- Events --> Kafka[(Kafka)]
  Keycloak -- Tokens --> mako
```

Netzbetreiber und Messstellenbetreiber werden in Tests und in der Demo durch `mako-simulator` ersetzt. Der Austausch läuft über Dateien (Dateisystem oder SFTP). Echtes AS4 ist nicht Teil des Projekts.

## 4 Lösungsstrategie

Offen. Kurzfassung bis dahin: modularer Monolith mit Spring Modulith ([ADR 0002](../adr/0002-modularer-monolith.md)), Outbox über die Event Publication Registry ([ADR 0006](../adr/0006-outbox-ueber-spring-modulith.md)), Anmeldung über Keycloak ([ADR 0011](../adr/0011-keycloak.md)).

## 5 Bausteinsicht

| Baustein | Art | Aufgabe |
| --- | --- | --- |
| `mako-kalender` | Java-Bibliothek ohne Framework (`de.dmnsoftware.kalender`) | Werktage der Marktkommunikation aus Daten je Jahr, siehe [ADR 0013](../adr/0013-werktagskalender-als-daten.md) |
| `mako-edifact` | Java-Bibliothek ohne Framework | EDIFACT lesen und schreiben, typisierte Modelle |
| `mako-app` | Spring-Boot-Anwendung | die sechs fachlichen Module |
| `mako-simulator` | Spring-Boot-Anwendung | simulierter Netzbetreiber und Messstellenbetreiber |
| `mako-cockpit` | Angular-Anwendung (geplant) | Klärfall-Cockpit |

Module in `mako-app`:

| Modul | Aufgabe | hängt ab von |
| --- | --- | --- |
| `transport` | Dateien annehmen und versenden, Dubletten per SHA-256 erkennen | |
| `edifact` | Interchanges und Nachrichten lesen, speichern, schreiben | `transport` |
| `pruefung` | Syntax- und AHB-Prüfung, CONTRL und APERAK | `edifact` |
| `prozesse` | Lieferantenwechsel, Abmeldung, Fristen | `pruefung`, `edifact` |
| `messwerte` | MSCONS-Import, Plausibilisierung, Ersatzwerte | `pruefung`, `edifact` |
| `klaerfall` | Klärfälle, Verlauf, Audit-Log | alle anderen Fachmodule |
| `plattform` | technischer Querschnitt: Flyway-Instanzen, Security, Rollen aus dem Token | keinem Fachmodul |

Jedes Fachmodul hat ein eigenes Datenbankschema und eine eigene Flyway-Instanz, dazu kommt das Schema `ereignisse` für die Event Publication Registry. Andere Module sehen nur sein Paket `api`. Warum die Abhängigkeiten in diese Richtung zeigen, steht in [ADR 0002](../adr/0002-modularer-monolith.md).

## 6 Laufzeitsicht

Offen. Kommt mit dem Lieferantenwechsel (Ablauf Ende zu Ende).

## 7 Verteilungssicht

Offen. Bis dahin: `compose.yaml` im Repo startet PostgreSQL, Kafka, Keycloak, App und Simulator.

## 8 Querschnittliche Konzepte

Offen. Geplant: Mandanten, Zeit und Zeitzonen, Fehlerbehandlung und Problem Details, Idempotenz, Logging und Tracing.

## 9 Architekturentscheidungen

Siehe [docs/adr](../adr/).

## 10 Qualitätsanforderungen

Offen.

## 11 Risiken und technische Schulden

Offen.

## 12 Glossar

| Begriff | Bedeutung |
| --- | --- |
| LF, LFN, LFA | Lieferant, neuer Lieferant, alter Lieferant |
| NB | Netzbetreiber (Verteilnetz) |
| MSB | Messstellenbetreiber |
| MaLo | Marktlokation, 11-stellige ID mit Prüfziffer |
| MeLo | Messlokation, 33 Zeichen, beginnt mit DE |
| MIG | Message Implementation Guide, Struktur einer Nachricht |
| AHB | Anwendungshandbuch, Regeln je Anwendungsfall |
| Prüfidentifikator | fünfstellige Nummer des Anwendungsfalls einer Nachricht |
| Klärfall | Vorgang, der nicht automatisch verarbeitet werden kann |
