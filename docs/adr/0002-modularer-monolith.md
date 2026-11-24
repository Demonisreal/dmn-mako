# 0002 Modularer Monolith mit Spring Modulith

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

dmn-mako hat sechs fachliche Bereiche: Transport von Dateien, EDIFACT, Prüfung, Prozesse mit Fristen, Messwerte und Klärfälle. Sie sollen getrennt entwickelt und getestet werden können, ohne dass ein kleines Team sechs Dienste betreiben muss.

## Entscheidungstreiber

- ein Deployment und eine Datenbank, einfacher Betrieb auf einem Server
- harte Grenzen, die ein Test prüft und nicht nur eine Konvention
- spätere Herauslösung eines Moduls (zuerst `messwerte`) ohne Umbau der anderen

## Entscheidung

Ein Spring-Boot-Artefakt `mako-app` mit sechs Modulen unter `de.dmnsoftware.mako`. Spring Modulith prüft die Grenzen in `ModularityTest` mit `ApplicationModules.of(MakoApplication.class).verify()`.

**Plattform.** Neben den sechs Fachmodulen gibt es das technische Modul `plattform`. Es enthält Querschnitt ohne Fachbezug: die Flyway-Instanzen aller Schemas, die Security-Konfiguration und die Umwandlung der Keycloak-Rollen. Fachmodule hängen nicht von `plattform` ab, und `plattform` hängt von keinem Fachmodul ab. Die Flyway-Konfiguration liegt dort und nicht in jedem Modul, weil sechs gleiche Klassen sonst nur Kopien wären. Die Schemanamen bleiben trotzdem den Modulen zugeordnet. `plattform` ist in `@Modulithic(sharedModules = "plattform")` als gemeinsames Modul eingetragen, damit es auch in Modultests (`@ApplicationModuleTest`) geladen wird. Die Kehrseite: Jedes Fachmodul darf dadurch auf alle öffentlichen Typen von `plattform` zugreifen. Deshalb ist dort alles package-private, und `ModularityTest` hält diese Erlaubnis ausdrücklich fest.

**Sichtbarkeit.** Jedes Modul hat ein Paket `api`, das als Named Interface `api` veröffentlicht ist. Alles andere liegt unter `internal` und ist für andere Module unsichtbar. Erlaubte Abhängigkeiten stehen in `package-info.java` mit der Schreibweise `"edifact :: api"`.

**Hexagon im Modul.** `internal/domain` ist reines Java ohne Spring und ohne JPA. `internal/application` enthält die Use Cases und als einzige Schicht `@Transactional`. `internal/adapter` bindet Web, Datenbank und Messaging an. ArchUnit-Regeln sichern das ab. Jede Regel hat einen Negativtest gegen eine absichtlich falsche Klasse, damit die Regel auch dann etwas beweist, wenn die Module noch leer sind.

**Richtung der Events.** Die erste Fassung der Events sah so aus, gedacht als „wer schickt, wer hört zu“:

| Event | Von | An |
| --- | --- | --- |
| `NachrichtEmpfangen` | transport | edifact |
| `NachrichtGelesen`, `NachrichtUnlesbar` | edifact | pruefung, klaerfall |
| `NachrichtGeprueft`, `PruefungFehlgeschlagen` | pruefung | prozesse, messwerte, klaerfall |
| `VorgangGestartet`, `VorgangAbgeschlossen` | prozesse | klaerfall, Kafka |
| `FristLaeuftAb`, `FristAbgelaufen` | prozesse | klaerfall |
| `NachrichtZumVersand` | prozesse, pruefung | edifact, dann transport |
| `MesswerteImportiert`, `MesswertUnplausibel` | messwerte | klaerfall, Kafka |

Legt man jedes Event in das Modul, das es verschickt, entstehen Zyklen:

- `transport` meldet `NachrichtEmpfangen` an `edifact`, beim Versand müsste `transport` aber auf ein Event aus `edifact` hören
- `edifact`, `pruefung` und `prozesse` bilden einen Kreis, weil `prozesse` `NachrichtZumVersand` an `edifact` schickt

Spring Modulith lehnt Zyklen ab. Deshalb gilt:

- **Meldungen** (etwas ist passiert, zum Beispiel `NachrichtEmpfangen`, `NachrichtGelesen`, `NachrichtGeprueft`) liegen im `api` des Senders. Wer reagieren will, hängt vom Sender ab.
- **Aufträge** (etwas soll passieren, zum Beispiel `NachrichtZumVersand`, `DateiZumVersand`) liegen im `api` des Empfängers. Wer etwas beauftragt, hängt vom Ausführenden ab.

Alle Events aus der Tabelle bleiben erhalten, nur ihr Ort folgt dieser Regel. Daraus ergibt sich ein Graph ohne Zyklus:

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

Ein Pfeil heißt „hängt ab von“.

**Datenbank.** Jedes Modul besitzt ein eigenes PostgreSQL-Schema mit demselben Namen. Es gibt keine Fremdschlüssel und keine Joins über Schemagrenzen, andere Module werden nur per ID referenziert. Jedes Modul hat eine eigene Flyway-Instanz mit eigener History-Tabelle im eigenen Schema und Migrationen unter `db/migration/<modul>`. So kollidieren Versionsnummern zweier Module nie, und ein herausgelöstes Modul nimmt seine Migrationen einfach mit. Boot ordnet Beans, die die Datenbank benutzen (`JdbcTemplate`, später die `EntityManagerFactory`), automatisch hinter alle Beans, die sie initialisieren. Dazu gehören auch die eigenen `FlywayMigrationInitializer`. Die Event Publication Registry startet deshalb erst nach den Migrationen, und wenn JPA dazukommt, braucht es kein zusätzliches `@DependsOn`.

## Verworfene Alternativen

- **Microservices je Modul.** Sechs Deployments, sechs Datenbanken, verteilte Transaktionen über Sagas und ein Netzwerk zwischen allem. Bei einem Team und einem Mandanten pro Lieferant kostet das mehr, als es bringt. Microservices wären richtig, wenn Teile unabhängig skalieren oder von getrennten Teams im eigenen Takt ausgerollt werden müssen. Bei `messwerte` mit Millionen Werten am Tag ist das am ehesten zu erwarten.
- **Ein Modul, Trennung nur über Pakete.** Ohne Prüfung verwischen die Grenzen in jedem Projekt nach einigen Monaten.
- **Gemeinsames Event-Modul für alle Events.** Damit gäbe es keine Zyklen, aber ein Modul, an dem alle hängen und das jede fachliche Änderung mitmacht. Die Regel Meldung/Auftrag hält die Events bei den Modulen, die sie fachlich besitzen.
- **Eine Flyway-Instanz für alle Schemas.** Das ist einfacher, aber die Migrationen aller Module teilen sich eine Versionsfolge und eine History-Tabelle. Eine Herauslösung müsste das wieder entflechten.

## Folgen

- Gut: Ein `make up` startet das ganze System. Grenzverletzungen brechen den Build.
- Gut: `messwerte` lässt sich später herauslösen. Seine Events gehen dann über Kafka statt über die Registry, und das Schema zieht in eine eigene Datenbank um.
- Schlecht: Alle Module teilen sich eine JVM und eine Datenbank. Ein Speicherleck oder eine teure Abfrage in einem Modul trifft alle.
- Schlecht: Sieben Flyway-Instanzen (sechs Module und `ereignisse`) brauchen eigene Konfiguration statt der Boot-Automatik.

## Nachtrag: Events und Schnittstellen der Eingangsprüfung

Mit der Eingangsprüfung haben die Events ihre endgültigen Namen bekommen. Die Regel Meldung/Auftrag bleibt unverändert.

| Modul (`api`) | Meldungen | Aufträge, die das Modul annimmt | Schnittstellen |
| --- | --- | --- | --- |
| `transport` | `DateiEmpfangen` | `DateiZumVersand` | `Eingangsdateien` (Inhalt einer eingegangenen Datei öffnen) |
| `edifact` | `InterchangeGelesen`, `InterchangeUnlesbar`, `InterchangeAbgebrochen` | `NachrichtZumVersand` mit `ContrlZumVersand` und `AntwortdateiZumVersand` | `Nachrichten` (Rohling einer gelesenen Nachricht für die Prüfung) |
| `pruefung` | `NachrichtGeprueft`, `PruefungFehlgeschlagen` mit `UebertragungsdateiAbgelehnt`, `UebertragungsdateiZurKlaerung`, `NachrichtAbgelehnt`, `GeschaeftsvorfallAbgelehnt`, `GeschaeftsvorfallZurKlaerung` | | `Zuordnungsauskunft`, `Ausgangspruefung` |

- **Mandant:** Jedes Event trägt den Mandanten, damit kein Listener ihn aus einer ID herleiten muss.
- **Umbenennungen:**
  - Aus `NachrichtEmpfangen` wurde `DateiEmpfangen`, weil `transport` Dateien kennt und keine Nachrichten.
  - Aus `NachrichtGelesen` und `NachrichtUnlesbar` wurden die drei Interchange-Events, weil eine Übertragungsdatei mehrere Nachrichten tragen kann und als Ganzes abgelehnt wird.
- **Zuordnungsauskunft:** Sie ist ein Port in `pruefung.api`, den `prozesse` umsetzt. So fragt die Prüfung nach dem Vorgang, ohne von `prozesse` abzuhängen. Gibt es keine Umsetzung, gilt die Zuordnung als „nicht geprüft“, und der Grund steht im Prüfergebnis.
- **Ausgangspruefung:** Sie prüft ausgehende UTILMD gegen dieselben Schablonen, bevor `prozesse` einen Versand beauftragt.
- **Werktagskalender:** Er ist kein App-Modul, sondern die Bibliothek `mako-kalender` (ADR 0013), weil `pruefung` und `prozesse` ihn beide brauchen. Die Bean stellt `plattform` bereit, ebenso eine gemeinsame `Clock`.

## Nachtrag: Lieferantenwechsel

Mit dem Lieferantenwechsel kommen neue Events, eine Schnittstelle von `plattform` und neue Abhängigkeiten dazu.

| Modul (`api`) | Meldungen | Aufträge, die das Modul annimmt | Schnittstellen |
| --- | --- | --- | --- |
| `edifact` | zusätzlich `NachrichtVersendet`, `ContrlEmpfangen` | zusätzlich `UtilmdZumVersand` | |
| `prozesse` | `VorgangGestartet`, `VorgangAbgeschlossen`, `VorgangWiedereroeffnet`, `VorgangInKlaerung`, `FristLaeuftAb`, `FristAbgelaufen` | | |

- **`plattform :: mandant`:** In `plattform` ist sonst alles package-private. Den Mandantenkontext brauchen aber mehrere Module, und ein eigener Typ je Modul würde sicherheitskritischen Code verdoppeln. Er ist deshalb eine benannte Schnittstelle (`@NamedInterface("mandant")`) mit `Mandantenkontext` und `Mandantenfilter`. Siehe [ADR 0008](0008-mandanten-per-tenantid.md).
- **Abhängigkeiten:** `prozesse` hängt von `pruefung :: api`, `edifact :: api` und `plattform :: mandant` ab. `klaerfall` hört zusätzlich auf die Events von `prozesse`. `ModularityTest` hält die erlaubten Abhängigkeiten je Modul fest.
- **Zuordnungsauskunft und Ausgangsprüfung:** `prozesse` setzt die `Zuordnungsauskunft` aus `pruefung.api` um und ruft vor jedem Versand die `Ausgangspruefung` auf. Eine gebaute UTILMD, die gegen das AHB verstößt, ist ein Programmierfehler. Sie wird nicht gesendet, und die Transaktion rollt zurück.
- **Messwerte:** `prozesse` hängt noch nicht von `messwerte` ab. Den Schlusswert erkennt es später am Event des Messwertimports, die Abhängigkeit zeigt dann von `prozesse` nach `messwerte :: api`, ohne Zyklus.
