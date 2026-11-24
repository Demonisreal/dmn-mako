# 0005 Zustandsautomaten selbst gebaut

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

Der Lieferantenwechsel nach LFW24 besteht aus zwei Vorgängen mit eigenem Zustand: dem Lieferbeginn, bei dem wir neuer Lieferant sind, und dem Lieferende, bei dem wir alter Lieferant sind. Jeder Vorgang reagiert auf eingehende UTILMD-Antworten, APERAK-Quittungen und abgelaufene Fristen. Die Nachrichten kommen asynchron und nicht immer in der Reihenfolge, die der Prozess beschreibt. Eine 55036 kann zum Beispiel vor der Versandmeldung unserer Anmeldung eintreffen.

Die Übergänge hängen an Fachwissen:

- Stichzeit 09:00 am ersten Werktag nach dem Übertragungstag
- Eingang bis 07:00
- Vertragsbindung, Messtechnik
- ein fehlendes Kalenderjahr

Eine Lücke in der Übergangstabelle bemerkt man im Betrieb erst, wenn ein Vorgang hängen bleibt.

## Entscheidungstreiber

- Für jede Kombination aus Zustand und Ereignis gibt es eine bewusste fachliche Entscheidung, und ein Test prüft, dass keine fehlt.
- Die Domain bleibt frei von Spring (ArchitekturTest).
- Der Zustand lebt im Aggregat und in einer Tabelle, nicht in einem zweiten Speicher einer Engine.
- Wächter sind gewöhnlicher, typisierter Code mit `Werktagskalender` und `Fristenrechner`.

## Entscheidung

- **Übergang als reine Funktion:** Aus Aggregatzustand und Ereignis wird ein `Uebergang`. Er ist sealed, mit den Varianten `Weiter`, `Selbst` und `Verboten`, und trägt eine Liste von `Aktion`, ebenfalls sealed: Nachricht senden, Frist setzen oder aufheben, Klärung melden, Belieferung anlegen oder beenden.
- **Ausführung:** Die Domain führt nichts selbst aus. Die Anwendungsschicht setzt die Aktionen in Nachrichten, Fristzeilen und Klärfälle um, in derselben Transaktion wie den neuen Zustand.
- **Vollständigkeit:** `switch`-Ausdrücke über sealed Typen und Enums sind erschöpfend. Vergisst jemand eine Kombination, bricht schon der Compiler ab.
- **Testorakel:**
  - Die Übergangstabelle steht von Hand geschrieben als CSV, je Zelle mit Fundstelle in GPKE bzw. AHB (`mako-app/src/test/resources/prozesse/lieferbeginn-uebergaenge.csv` und `lieferende-uebergaenge.csv`).
  - Der Test erzeugt das Kreuzprodukt aus den Enums und scheitert, wenn eine Zeile fehlt. Eine neue Ereignisart zwingt also zu einer Entscheidung für jeden Zustand.
- **Reihenfolge:** Property-Tests prüfen alle Reihenfolgen der asynchron eintreffenden Antworten. Jede plausible Reihenfolge endet im selben Zustand.
- **Umfang heute:** zwei Automaten mit 6 und 7 Zuständen, je 9 Ereignisarten, also 117 Zellen. Die CSV-Dateien haben genau so viele Zeilen.

## Verworfene Alternativen

- **Spring Statemachine:**
  - Das Projekt ist archiviert (`spring-attic/spring-statemachine`, „no longer maintained“). Das letzte Release 4.0.2 vom Juni 2026 baut gegen Spring Boot 3.5 und Spring Framework 6.2. Eine Linie für Boot 4 gibt es nicht.
  - Auch unabhängig davon passt es nicht: Der Zustand liegt in einem Maschinenobjekt mit eigenem Persister neben dem Aggregat, und Guards bekommen eine Kontext-Map statt typisierter Ereignisse.
- **Camunda:**
  - Camunda 7 Community hat mit 7.24 (Oktober 2025) das letzte Release bekommen und erhält keine Sicherheitskorrekturen mehr.
  - Camunda 8 steht seit 8.6 unter der Camunda License. Der Produktivbetrieb im eigenen Rechenzentrum braucht eine Enterprise-Lizenz, dazu einen eigenen Cluster aus Gateway, Brokern und Exportern.
- **Flowable:**
  - Flowable 8.0 (Februar 2026, Apache 2.0) ist gepflegt und unterstützt Spring Boot 4.
  - Für zwei Automaten kämen aber eine BPMN-Engine mit eigenen Tabellen, eine zweite Modellsprache und Wächter als Ausdrücke dazu. Das wäre mehr Betrieb als Nutzen.
- **Temporal:** Das SDK ist Apache 2.0 und läuft mit Boot 4, braucht aber einen eigenen Temporal-Dienst. Durable Execution löst ein anderes Problem als eine Übergangstabelle.

## Folgen

- **Gut:**
  - Der Compiler und das Testorakel sorgen dafür, dass jede Zelle eine Entscheidung hat.
  - Die Automaten sind ohne Spring und ohne Datenbank testbar, in Millisekunden.
- **Schlecht:**
  - Persistenz, Wiederaufnahme und Fristenlauf sind eigener Code.
  - Es gibt keine grafische Prozessansicht. Die Laufzeitsicht in arc42 zeigt die Abläufe als Diagramm.
- **Kipppunkt:** Eine Prozess-Engine, heute am ehesten Flowable, lohnt sich, sobald eines davon eintritt:
  - mehr als eine Handvoll langer, verzweigter Prozesse (GPKE vollständig, WiM, MaBiS)
  - menschliche Aufgaben mit eigener Oberfläche
  - Fachabteilungen, die Abläufe ohne Release ändern sollen

## Quellen

Stand: 23.11.2026.

- **Spring Statemachine:** github.com/spring-attic/spring-statemachine (Release v4.0.2, README), Maven Central `spring-statemachine-core`
- **Camunda:** camunda.com/blog/2025/02/camunda-7-enterprise-end-of-life-extension, docs.camunda.io/docs/reference/licenses, docs.camunda.io/docs/components/zeebe/technical-concepts/architecture
- **Flowable:** github.com/flowable/flowable-engine (Release 8.0.0, Spring-Boot-Doku)
- **Temporal:** Maven Central `io.temporal:temporal-sdk` 1.41.1, github.com/temporalio/sdk-java (Releases)
