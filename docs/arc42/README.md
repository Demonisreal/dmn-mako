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
- **Lieferantenwechsel:** zwei selbst gebaute Zustandsautomaten mit einer Übergangstabelle als Testorakel ([ADR 0005](../adr/0005-zustandsautomaten-selbst-gebaut.md)). Wie das Lieferende mit Widerspruch, Fiktion und der 55037 umgeht, steht in [ADR 0015](../adr/0015-lieferende-widerspruch-und-lesarten.md).
- **Mandanten:** Trennung in der Anwendung über `@TenantId` und einen Mandantenkontext, der vor jeder Transaktion gebunden wird ([ADR 0008](../adr/0008-mandanten-per-tenantid.md)).
- **Datenbankrollen:** Migration und Anwendung verbinden sich mit getrennten Rollen. Was nur wachsen darf, sichert die Datenbank ([ADR 0016](../adr/0016-getrennte-datenbankrollen.md)).
- **Transport:** hinter einem Port, umgesetzt für Verzeichnisse je Kanal ([ADR 0009](../adr/0009-transport-hinter-einem-port.md)).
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

### Modul `prozesse`

`prozesse` wickelt den Lieferantenwechsel ab, als neuer Lieferant (Lieferbeginn) und als alter Lieferant (Lieferende). Es hängt von `pruefung :: api`, `edifact :: api` und `plattform :: mandant` ab.

| Paket | Inhalt |
| --- | --- |
| `api` | Ereignisse für andere Module und für Kafka: `VorgangGestartet`, `VorgangAbgeschlossen`, `VorgangWiedereroeffnet`, `VorgangInKlaerung`, `FristLaeuftAb`, `FristAbgelaufen` |
| `internal/domain` | die Automaten `Lieferbeginn` und `Lieferende`, `Beendigungsentscheidung`, `Fristenrechner`, der Bau der ausgehenden UTILMD (`Anmeldungsbau`, `Beendigungsantwortbau`); ohne Spring |
| `internal/application` | Anwendungsfälle mit Transaktion: `LieferbeginnAnlegen`, `Lieferanmeldungen` (Idempotenz und Vorlauffrist der API), `NachrichtVerarbeiten`, `VersandVerbuchen`, `FristBearbeiten`, `Fristenlauf`; dazu die Ports |
| `internal/adapter/persistenz` | JPA-Entities mit `@TenantId` und ihre Repositories |
| `internal/adapter/pruefung` | `JdbcZuordnungsauskunft` für `pruefung` und die gemeinsame Suche nach dem passenden Lieferende |
| `internal/adapter/ereignisse` | Listener auf `NachrichtGeprueft`, `NachrichtVersendet` und `ContrlEmpfangen` |
| `internal/adapter/zeitplan` | Takt des Fristenlaufs mit `FOR UPDATE SKIP LOCKED`, Aufräumen der Idempotency-Keys |
| `internal/adapter/web` | Vertriebs-API mit Problem Details |
| `internal/adapter/kafka` | Auswahl und Routing der Ereignisse nach `mako.vorgaenge.v1` |

Die Automaten liefern zu jedem Ereignis einen Übergang und eine Liste von Aktionen. `Vorgangsfuehrung` führt die Aktionen aus: Fristen setzen oder erledigen, Belieferung anlegen oder beenden, Klärung melden, Vorgang abschließen oder wiedereröffnen. Ausgehende Nachrichten baut `Nachrichtenversand`, prüft sie gegen das AHB und veröffentlicht `UtilmdZumVersand`. Verstößt eine gebaute Nachricht gegen das AHB, ist das ein Programmierfehler. Sie wird nicht gesendet, und die Transaktion rollt zurück.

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

### Lieferbeginn über die Vertriebs-API

```mermaid
sequenceDiagram
  participant V as Vertriebssystem
  participant Pz as prozesse
  participant Pr as pruefung
  participant E as edifact
  participant T as transport
  participant NB as Netzbetreiber
  V->>Pz: POST /api/vertrieb/lieferanmeldungen, Idempotency-Key
  Pz->>Pz: Prüfziffern, Vorlauffrist, Vorgang ANGELEGT, Frist VERSAND
  Pz->>Pr: Ausgangsprüfung der 55001
  Pz-->>E: UtilmdZumVersand
  Pz->>V: 202, Location
  E-->>T: DateiZumVersand
  T->>NB: UTILMD 55001
  T-->>E: DateiVersendet
  E-->>Pz: NachrichtVersendet
  Pz->>Pz: GESENDET, Fristen APERAK und Antwort des NB
  NB->>T: APERAK 312, UTILMD 55002
  T-->>Pr: über edifact gelesen und geprüft
  Pr-->>Pz: NachrichtGeprueft
  Pz->>Pz: ANERKANNT, dann ZUGEORDNET, Belieferung anlegen
  Pz-->>Pz: VorgangAbgeschlossen, auch nach Kafka
  V->>Pz: GET Stand: BESTAETIGT
```

- Wiederholt das Vertriebssystem die Anfrage mit gleichem Schlüssel und gleichem Inhalt, bekommt es dieselbe Anmeldung zurück. Mit anderem Inhalt antwortet die App mit `422`.
- Lehnt der Netzbetreiber ab (55003), weist er per APERAK 313 oder CONTRL zurück oder kommt eine Antwort nicht rechtzeitig, endet der Vorgang bzw. entsteht ein Klärfall mit Grund und Priorität.
- Vor der Annahme prüft `pruefung` jede eingehende Antwort gegen den Bestand: Eine 55002 ohne eigene Vorgangsnummer bekommt eine APERAK 313 mit Z33.

### Lieferende mit Widerspruch

```mermaid
sequenceDiagram
  participant NB as Netzbetreiber
  participant Pr as pruefung
  participant Pz as prozesse
  NB->>Pr: UTILMD 55010 Beendigungsanfrage
  Pr->>Pz: Zuordnungsauskunft: MaLo beliefert?
  Pr-->>Pz: NachrichtGeprueft
  Pz->>Pz: Entscheidung: Vertragsbindung, also Widerspruch A35
  Pz->>NB: UTILMD 55012
  Pz->>Pz: WIDERSPROCHEN
  NB->>Pz: APERAK 312, ändert den Zustand nicht
  Pz->>Pz: Beendigungsfrist abgelaufen: BELIEFERUNG_BLEIBT
  NB->>Pr: UTILMD 55037 trotz Widerspruch
  Pr->>Pz: Zuordnungsauskunft: passendes Lieferende?
  Pr-->>Pz: NachrichtGeprueft
  Pz->>Pz: ENDE_ANGEKUENDIGT, Belieferung beenden, Frist Schlusswert
  Pz-->>Pz: VorgangWiedereroeffnet, VorgangInKlaerung WIDERSPRUCH_UEBERGANGEN
```

- Ohne Vertragsbindung stimmt `prozesse` mit A36 zu (55011). Kommt die Anfrage nach der Stichzeit an, widerspricht es mit A43. Antwortet es selbst zu spät, gilt die Zustimmung als erteilt (ZUSTIMMUNG_FINGIERT, mit Klärfall).
- Kommt die 55037 vor dem Ablauf der Beendigungsfrist, geht der Vorgang direkt von WIDERSPROCHEN nach ENDE_ANGEKUENDIGT, mit demselben Klärfall, aber ohne Wiedereröffnung.
- Den Schlusswert erkennt `prozesse` erst, wenn der Messwertimport ihn meldet. Bis dahin bleibt der Vorgang in ENDE_ANGEKUENDIGT mit offener Frist SCHLUSSWERT.

## 7 Verteilungssicht

Offen. Bis dahin: `compose.yaml` im Repo startet PostgreSQL, Kafka, Keycloak, App und Simulator.

## 8 Querschnittliche Konzepte

- **Mandant:**
  - Jede Tabelle hat `mandant_id`, und jedes Event trägt den Mandanten. Der Mandant ist die MP-ID des Lieferanten.
  - Der Mandant kommt aus dem Eingangskanal, nicht aus dem Inhalt der Datei. Bei der API kommt er aus dem Claim `mandant` des Tokens.
  - In `prozesse` filtert Hibernate jede Abfrage über `@TenantId` nach dem Mandanten, der für die Anfrage bzw. das Ereignis gebunden ist. Die beiden Zugriffe über `JdbcClient` nehmen ihn als Parameter. `MandantentrennungIT` prüft jede Repository-Methode und jeden dieser Zugriffe mit fremden Daten ([ADR 0008](../adr/0008-mandanten-per-tenantid.md)).
  - Seine Marktpartner-IDs stehen in `mako.mandanten`. Daraus entstehen UCI 7 und der Absender jeder Antwort.
- **Zeit:**
  - Gespeichert wird in UTC.
  - Fristen und Kalendertage rechnen in `Europe/Berlin`.
  - Die Uhr ist eine Bean (`Clock`). Domain-Code liest nie die Systemuhr, ArchUnit prüft das.
- **Idempotenz:**
  - Jeder Listener schreibt zuerst eine Zeile mit eindeutigem Schlüssel (insert first).
  - Kommt ein Event noch einmal, entsteht weder eine zweite Zeile noch ein zweites Event.
  - In `prozesse` ist das je Eingang die Zeile in `eingang_verarbeitet` (Nachricht und Vorgangsnummer). Eine Versandmeldung findet ihren Vorgang über den Versandauftrag, ein zweites Mal ist sie für den Automaten ein Übergang ohne Wirkung.
  - Die Vertriebs-API verlangt bei `POST` einen Idempotency-Key. Gleicher Schlüssel und gleicher Inhalt (SHA-256 über das JSON mit sortierten Feldern) ergeben dieselbe Anmeldung, 24 Stunden lang ([ADR 0017](../adr/0017-idempotency-key-der-vertriebs-api.md)). Unabhängig davon verhindert ein partieller Unique-Index eine zweite offene Anmeldung für MaLo und Beginn.
- **Nebenläufigkeit:**
  - Jeder Vorgang hat eine Versionsspalte. Ändern zwei Ereignisse denselben Vorgang gleichzeitig, scheitert das spätere am Versionsvergleich und wird bis zu dreimal wiederholt (`@Retryable`). Damit das so ist, schreibt `prozesse` den Vorgang vor dem neuen Schritt in die Datenbank. Sonst träfe der zweite Thread zuerst die Eindeutigkeit der Schrittnummer, und die Wiederholung griffe nicht.
  - Wiederholt wird jede `ConcurrencyFailureException`, also auch ein Deadlock (40P01) oder eine Sperre, die nicht zu bekommen war. Fristenlauf und Eingang sperren Frist und Vorgang in umgekehrter Reihenfolge, ein Deadlock zwischen beiden ist möglich. `VorgangNebenlaeufigIT` erzwingt ihn und prüft, dass weder der Fristablauf noch die Bestätigung verloren geht.
  - Gelingt auch die Wiederholung nicht, bleibt die Publikation offen und wird neu zugestellt.
  - Den Fristenlauf können mehrere Instanzen gleichzeitig ausführen. Jede Frist wird per `FOR UPDATE SKIP LOCKED` gesperrt und nur von einer Instanz bearbeitet. Jede Frist läuft für sich: Ein Konflikt wird bis zu dreimal wiederholt, jeder andere Fehler landet im Log und in der Metrik `mako.fristen.fehler`, und der Lauf macht mit der nächsten Frist weiter. Die gescheiterte Frist stellt er zurück (`fehlversuche`, `naechster_versuch_um`), der Abstand wächst wie bei der Neuzustellung von 1 auf höchstens 30 Minuten. Nach dem fünften Fehlversuch sucht der Lauf sie nicht mehr, und es entsteht ein Klärfall FRIST_NICHT_BEARBEITBAR mit hoher Priorität.
  - Isolation ist `READ COMMITTED`. Eindeutigkeit sichern Constraints, nicht `SERIALIZABLE`.
  - Ereignisse eines Schritts laufen in den Listenern anderer Module parallel. Was ein Klärfall über den Abschluss oder die Wiedereröffnung seines Vorgangs wissen muss, trägt deshalb `VorgangInKlaerung` selbst. Den Hinweis daraus schreibt der Klärfall mit der Kennung des Abschlussereignisses als Quelle, kommt `VorgangAbgeschlossen` später an, ist er schon da. Die Nummer eines Eintrags vergibt `klaerfall` unter einer Advisory-Sperre je Klärfall (`pg_advisory_xact_lock`). `select … for update` geht nicht, weil `mako_app` auf `klaerfall` kein `UPDATE`-Recht hat ([ADR 0016](../adr/0016-getrennte-datenbankrollen.md)).
- **Feindliche Dateien:**
  - Der EDIFACT-Leser hat Grenzen für Segmentlänge, Elemente und Komponenten, Dateigröße, Segmente je Nachricht und Nachrichten je Datei, dazu eine eigene Grenze für gesammelte Nachrichten.
  - Das Lesen hat ein Zeitlimit, die Prüfung eine eigene Prüfzeitgrenze.
  - Dateien über `mako.eingang.hoechstgroesse` nimmt `transport` gar nicht erst an.
  - Nachrichten werden einzeln geprüft, damit der Speicher nicht mit der Dateigröße wächst.
  - Fehlermeldungen enthalten keine Werte aus der Datei.
- **Nachvollziehbarkeit:** Jedes Prüfergebnis speichert den Regelstand (Verzeichnis und SHA-256 aller Regeldateien).
- **Fehler der API:** Problem Details (RFC 9457) mit Typen unter `/probleme/…`, ohne Eingabewerte und ohne Stacktrace. Die Schnittstelle ist in [docs/api/vertrieb.yaml](../api/vertrieb.yaml) beschrieben, ein Test vergleicht sie mit der laufenden Anwendung.
- **Zeichensatz der API:** Die UTILMD geht mit dem Zeichensatz UNOC (ISO 8859-1) hinaus. Die Vertriebs-API weist deshalb jedes Textfeld mit einem Zeichen außerhalb von U+0020 bis U+007E und U+00A0 bis U+00FF mit `400` und dem Typ `/probleme/zeichensatz` ab. Das Problem nennt Feld und Zeichen (`"zeichen": "U+015E"`), nicht den Wert. Eine stille Umschrift, etwa Ş zu S, gibt es nicht. Wie der Name eines Kunden beim Netzbetreiber ankommt, entscheidet der Vertrieb, nicht die Schnittstelle.
- **Offen:** Logging und Tracing.

## 9 Architekturentscheidungen

Siehe [docs/adr](../adr/).

## 10 Qualitätsanforderungen

Offen.

## 11 Risiken und technische Schulden

Bekannte Grenzen des Lieferantenwechsels, bewusst nicht gelöst:

- **Reihenfolge von Versandmeldung und Fristenlauf beim Lieferende:** Geht unsere Antwort auf eine 55010 vor 09:00 hinaus, die Versandmeldung wird aber erst nach dem Fristenlauf verarbeitet, steht der Vorgang auf ZUSTIMMUNG_FINGIERT. Die spätere Versandmeldung ändert daran nichts. Das Ergebnis hängt dann von der Verarbeitungsreihenfolge ab, nicht vom Versandzeitpunkt.
- **Nicht baubare eigene Antwort:** Verstößt unsere 55011/55012 gegen die Ausgangsprüfung, rollt die ganze 55010 zurück. Es entsteht weder Vorgang noch Klärfall, nur ein Log-Eintrag nach der letzten Neuzustellung. Um 09:00 gilt die Zustimmung dann als erteilt.
- **Antworten ohne Vorgang:** Die Zuordnungsauskunft prüft vor der APERAK, die Verarbeitung läuft später. Ändert sich der Vorgang dazwischen, etwa weil der Fristenlauf ein Lieferende als BELIEFERUNG_BLEIBT schließt, findet die Verarbeitung keinen Vorgang mehr. Die Nachricht ist dann positiv quittiert, bewirkt aber nichts, und es entsteht kein Klärfall.
- **55010 ohne Antwort bei wiederverwendeter Vorgangsnummer:** Trägt eine 55010 eine Vorgangsnummer doppelt in derselben Nachricht, geht sie in die Klärung, ohne APERAK und ohne Antwort. Verwendet der Netzbetreiber eine schon bekannte Vorgangsnummer für eine andere Marktlokation erneut, quittiert die Prüfung sie positiv, und die Verarbeitung übergeht sie still. In beiden Fällen geht kein Widerspruch hinaus, und beim Netzbetreiber kann um 09:00 die Fiktion der Zustimmung greifen, auch bei Vertragsbindung. Abhilfe ist heute nur der Klärfall mit hoher Priorität im ersten Fall. Einen Weg, den Widerspruch aus mako heraus nachzuschicken, gibt es nicht ([ADR 0014](../adr/0014-antworten-auf-eingehende-dateien.md)).
- **Klärfälle bei doppelter Vorgangsnummer:** Jeder betroffene Vorgang wird ein eigener Klärfall VORGANGSNUMMER_DOPPELT mit hoher Priorität, ohne Rückmeldung an den Absender. Ein Partner im Kanal kann so mit einer Datei sehr viele Klärfälle anlegen, in denen echte Fälle untergehen.
- **Netzbetreiber der Marktlokation:** Eine 55010 nimmt das System nur vom Netzbetreiber an, den es zur Marktlokation führt. Nach einem Netzbetreiberwechsel im Netzgebiet lehnt es die Anfrage des neuen Netzbetreibers mit Z17 ab, bis die Stammdaten nachgezogen sind ([ADR 0015](../adr/0015-lieferende-widerspruch-und-lesarten.md)).
- **Urheber im Audit-Log:** Den Urheber eines Eintrags setzt die Anwendung über die Sitzungsvariable `mako.benutzer`. Wer die Verbindung der Anwendung übernimmt, kann Einträge einem anderen Nutzer zuschreiben ([ADR 0016](../adr/0016-getrennte-datenbankrollen.md)).
- **Austauschverzeichnis:** Symlinks erkennt der Adapter, Hardlinks nicht. Partnerzugänge dürfen keine Links anlegen ([ADR 0009](../adr/0009-transport-hinter-einem-port.md)).
- **Kafka-Topic für alle Mandanten:** `mako.vorgaenge.v1` trägt die Vorgänge aller Mandanten. Abnehmer müssen nach `mandant` filtern, ACLs und TLS gibt es lokal nicht.
- **Personendaten in der Event Publication Registry:** Das Ereignis zum Versand einer Anmeldung trägt die fertige UTILMD als Text und damit Name und Anschrift des Kunden. Scheitert der Versand endgültig, liegt es ohne Löschfrist in `ereignisse.aufgegeben`.
- **Keine Mengenbegrenzung der Vertriebs-API:** Es gibt kein Rate-Limit je Client und keine Obergrenze für den Request-Body.
- **Constraint-Namen aus der Fehlermeldung:** Hibernate liest den Namen eines verletzten Constraints aus dem Meldungstext von PostgreSQL. Bei einer anderen Sprache der Servermeldungen fällt die Abbildung auf `409` weg, und ein echter Konflikt wird zum `500` ([ADR 0017](../adr/0017-idempotency-key-der-vertriebs-api.md)).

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
