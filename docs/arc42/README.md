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

**Formate.** Die Bundesnetzagentur legt fest, welche Formatversion ab wann gilt, der BDEW pflegt die Dokumente unter dem Namen EDI@Energy. dmn-mako setzt den Stand um, der seit 01.10.2026 gilt ([Mitteilung Nr. 56](https://www.bundesnetzagentur.de/DE/Beschlusskammern/BK06/BK6_83_Zug_Mess/835_mitteilungen_datenformate/Mitteilung_56/Mitteilung_Nr_56.html)):

| Nachricht | Kennung im UNH | Dokumente |
| --- | --- | --- |
| UTILMD Strom | `UTILMD:D:11A:UN:S2.2` | MIG S2.2, AHB 2.2 |
| MSCONS | `MSCONS:D:04B:UN:2.5` | MIG 2.5, AHB 3.2 |
| APERAK | `APERAK:D:07B:UN:2.2` | MIG 2.2, AHB 1.1 |
| CONTRL | `CONTRL:D:3:UN:2.0b` | MIG 2.0b, AHB 1.0 |

Übergreifend gelten die Allgemeinen Festlegungen 6.1d. Zum 01.04.2027 ändern sich die EDIFACT-Formate nicht ([Mitteilung Nr. 58](https://www.bundesnetzagentur.de/DE/Beschlusskammern/BK06/BK6_83_Zug_Mess/835_mitteilungen_datenformate/Mitteilung_58/Mitteilung_Nr_58.html)). Formatwechsel kommen sonst in der Regel zum 1. April oder 1. Oktober, deshalb hängen Parser-Sichten und Prüfregeln immer an einer Formatversion.

**Prozesse.** Seit der Festlegung BK6-22-024 muss ein Lieferantenwechsel werktags innerhalb von 24 Stunden abgewickelt sein. Für die Datenformate gilt das seit 06.06.2025 ([Mitteilung Nr. 47](https://www.bundesnetzagentur.de/DE/Beschlusskammern/BK06/BK6_83_Zug_Mess/835_mitteilungen_datenformate/Mitteilung_47/Mitteilung_Nr_47.html)).

**Übertragung.** Im Markt werden Nachrichten per AS4 übertragen. In dmn-mako liegt der Transport hinter einer Schnittstelle. Vorgesehen sind Adapter für Dateisystem und SFTP, ein AS4-Adapter gehört nicht zum Umfang.

**Testdaten.** Alle Kennungen und Nachrichten in Tests sind erzeugt, mit gültiger Prüfziffer. Aus den BDEW-Dokumenten stammt nur die Beispiel-ID der Anwendungshilfe Identifikatoren, um das Prüfziffernverfahren gegen die Quelle zu testen.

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

- **Struktur:** modularer Monolith mit Spring Modulith ([ADR 0002](../adr/0002-modularer-monolith.md)). Module sprechen über Events, abgesichert durch eine Outbox in der Event Publication Registry ([ADR 0006](../adr/0006-outbox-ueber-spring-modulith.md)).
- **EDIFACT:** eine eigene, streamende EDIFACT-Bibliothek ohne Framework ([ADR 0003](../adr/0003-eigener-edifact-parser.md)).
- **AHB-Regeln als Daten:** Sie liegen versioniert unter `regeln/`, werden beim Start vollständig geprüft und dreiwertig ausgewertet ([ADR 0004](../adr/0004-ahb-regeln-als-daten.md)). Wann eine Datei mit CONTRL oder APERAK beantwortet wird, folgt den BDEW-Dokumenten ([ADR 0014](../adr/0014-antworten-auf-eingehende-dateien.md)).
- **Fristen:** Werktage der Marktkommunikation kommen aus Daten je Jahr ([ADR 0013](../adr/0013-werktagskalender-als-daten.md)).
- **Anmeldung:** über Keycloak ([ADR 0011](../adr/0011-keycloak.md)).

## 5 Bausteinsicht

| Baustein | Art | Aufgabe |
| --- | --- | --- |
| `mako-kalender` | Java-Bibliothek ohne Framework (`de.dmnsoftware.kalender`) | Werktage der Marktkommunikation aus Daten je Jahr, siehe [ADR 0013](../adr/0013-werktagskalender-als-daten.md) |
| `mako-edifact` | Java-Bibliothek ohne Framework (`de.dmnsoftware.edifact`) | EDIFACT lesen und schreiben, typisierte Sichten, Kennungen mit Prüfziffer, siehe [ADR 0003](../adr/0003-eigener-edifact-parser.md) |
| `mako-testdaten` | Java-Bibliothek, nur in Tests | gültige Nachrichten für Tests der anderen Bausteine |
| `mako-app` | Spring-Boot-Anwendung | die sechs fachlichen Module |
| `regeln/` | Daten (YAML) | AHB- und MIG-Regeln je Formatversion, Abdeckung in [docs/pruefung/abdeckung.md](../pruefung/abdeckung.md) |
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
| `plattform` | technischer Querschnitt: Flyway-Instanzen, Security, Rollen aus dem Token, Uhr und Werktagskalender als Beans | keinem Fachmodul |

Jedes Fachmodul hat ein eigenes Datenbankschema und eine eigene Flyway-Instanz, dazu kommt das Schema `ereignisse` für die Event Publication Registry. Andere Module sehen nur sein Paket `api`. Warum die Abhängigkeiten in diese Richtung zeigen, steht in [ADR 0002](../adr/0002-modularer-monolith.md).

## 6 Laufzeitsicht

### Eingang bis Antwort

```mermaid
sequenceDiagram
  participant P as Partner
  participant T as transport
  participant E as edifact
  participant Pr as pruefung
  P->>T: Datei
  T->>T: Größe prüfen, speichern, Dublette per SHA-256
  T-->>E: DateiEmpfangen
  E->>E: Interchange lesen, ohne Transaktion, Zeitlimit
  E-->>Pr: InterchangeGelesen / InterchangeUnlesbar / InterchangeAbgebrochen
  Pr->>Pr: Hülle, Syntax, AHB je Geschäftsvorfall, Prüfzeitgrenze
  Pr-->>E: ContrlZumVersand / AntwortdateiZumVersand
  E-->>T: DateiZumVersand
  T->>P: CONTRL bzw. APERAK 313 und 312
  Pr-->>Pr: NachrichtGeprueft / PruefungFehlgeschlagen
```

- Jeder Pfeil mit gestrichelter Linie ist ein Event über die Outbox. Jeder Schritt läuft in eigener Transaktion und schreibt zuerst seine eigene Zeile. Ein zweites Mal zugestellt, tut er nichts.
- Die Ergebnisse `NachrichtGeprueft` und `PruefungFehlgeschlagen` lesen `prozesse`, `messwerte` und `klaerfall`.
- Ein abgebrochenes Lesen (Zeitlimit, Lesefehler, Nachricht über 4 MiB) wird in `pruefung` zum Klärfall mit CONTRL-Frist, ohne Antwort.
- Scheitert ein Listener, stellt `plattform` das Event im Takt erneut zu. Nach einer Höchstzahl an Versuchen gibt das System auf und zählt das als Metrik.
- Welche Antwort in welchem Fall entsteht, steht in [ADR 0014](../adr/0014-antworten-auf-eingehende-dateien.md).

Der Lieferantenwechsel kommt als zweiter Ablauf dazu.

## 7 Verteilungssicht

Offen. Bis dahin: `compose.yaml` im Repo startet PostgreSQL, Kafka, Keycloak, App und Simulator.

## 8 Querschnittliche Konzepte

- **Mandant:**
  - Jede Tabelle hat `mandant_id`, und jedes Event trägt den Mandanten.
  - Der Mandant kommt aus dem Eingangskanal, nicht aus dem Inhalt der Datei.
  - Seine Marktpartner-IDs stehen in `mako.mandanten`. Daraus entstehen UCI 7 und der Absender jeder Antwort.
- **Zeit:**
  - Gespeichert wird in UTC.
  - Fristen und Kalendertage rechnen in `Europe/Berlin`.
  - Die Uhr ist eine Bean (`Clock`). Domain-Code liest nie die Systemuhr, ArchUnit prüft das.
- **Idempotenz:**
  - Jeder Listener schreibt zuerst eine Zeile mit eindeutigem Schlüssel (insert first).
  - Kommt ein Event noch einmal, entsteht weder eine zweite Zeile noch ein zweites Event.
- **Feindliche Dateien:**
  - Der EDIFACT-Leser hat Grenzen für Segmentlänge, Elemente und Komponenten, Dateigröße, Segmente je Nachricht und Nachrichten je Datei, dazu eine eigene Grenze für gesammelte Nachrichten.
  - Das Lesen hat ein Zeitlimit, die Prüfung eine eigene Prüfzeitgrenze.
  - Dateien über `mako.eingang.hoechstgroesse` nimmt `transport` gar nicht erst an.
  - Nachrichten werden einzeln geprüft, damit der Speicher nicht mit der Dateigröße wächst.
  - Fehlermeldungen enthalten keine Werte aus der Datei.
- **Nachvollziehbarkeit:** Jedes Prüfergebnis speichert den Regelstand (Verzeichnis und SHA-256 aller Regeldateien).
- **Offen:** Problem Details für die API, Logging und Tracing.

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
| Geschäftsvorfall | bei UTILMD ein Vorgang (ab IDE), bei MSCONS eine Nachricht |
| CONTRL | Syntaxfehlermeldung zu einer Übertragungsdatei |
| APERAK | Ergebnis der AHB-Prüfung je Geschäftsvorfall: 312 verarbeitbar, 313 mit Fehlercode |
| Regelstand | Verzeichnis unter `regeln/` plus SHA-256 aller Dateien |
