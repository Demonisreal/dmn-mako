# 0006 Outbox über Spring Modulith, Kafka nur nach außen

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Module sprechen über Events miteinander. Ein Use Case ändert seine Tabellen und veröffentlicht ein Event. Geht das Event verloren, nachdem die Transaktion committet hat, bleibt ein Vorgang stehen. Wird es verschickt, obwohl die Transaktion zurückrollt, reagiert ein anderes Modul auf etwas, das nie passiert ist. Das ist das Dual-Write-Problem.

## Entscheidungstreiber

- Event und Datenänderung sind entweder beide da oder beide nicht.
- Ein Listener, der fehlschlägt, verliert das Event nicht und kann es später noch einmal bekommen.
- Kein zusätzliches System für den Verkehr innerhalb der Anwendung.

## Entscheidung

Die Event Publication Registry von Spring Modulith dient als Transactional Outbox. Zusammen mit der Änderung schreibt die Transaktion einen Eintrag in `event_publication`. Listener mit `@ApplicationModuleListener` laufen nach dem Commit in eigener Transaktion. Erst wenn sie erfolgreich waren, wird der Eintrag als erledigt markiert. Schlägt ein Listener fehl, bleibt der Eintrag offen und geht nicht verloren. Von selbst stellt die Registry ihn nicht erneut zu: `spring.modulith.events.republish-outstanding-events-on-restart` steht in 2.2.0 standardmäßig auf `false`. Ob offene Einträge beim Start oder zeitgesteuert über `IncompleteEventPublications` neu zugestellt werden, wird mit den ersten Listenern festgelegt.

- Die Tabelle liegt im eigenen Schema `ereignisse` und gehört keinem fachlichen Modul.
- Ihr Inhalt kommt per Flyway, wörtlich aus `schema-postgresql.sql` von `spring-modulith-events-jdbc` 2.2.0. Das automatische Anlegen der Bibliothek ist abgeschaltet (`spring.modulith.events.jdbc.schema-initialization.enabled=false`), damit jede Tabellenänderung als Migration nachvollziehbar bleibt.
- Kafka bekommt nur ausgewählte Events, die das System verlassen: `VorgangGestartet`, `VorgangAbgeschlossen`, `MesswerteImportiert` und `MesswertUnplausibel`. Die Externalisierung kommt mit dem Lieferantenwechsel und läuft ebenfalls über die Registry.

Sobald offene Einträge erneut zugestellt werden, kann ein Listener dasselbe Event zweimal bekommen, etwa wenn er seine Arbeit erledigt hat, der Eintrag aber vor dem Abschluss nicht mehr als erledigt markiert wurde. Deshalb muss jeder Listener idempotent sein. Wie das je Listener gelöst ist, beschreibt der Lieferantenwechsel.

## Verworfene Alternativen

- **Direkt aus der Transaktion an Kafka senden.** Das ist das klassische Dual Write: Kafka bestätigt, danach rollt die Datenbank zurück, oder umgekehrt.
- **Kafka auch für den internen Verkehr.** Das ginge, aber jeder Test bräuchte einen Broker, und die Reihenfolge innerhalb einer Transaktion wird schwerer nachvollziehbar.
- **Eigene Outbox-Tabelle mit eigenem Poller.** Das macht dasselbe wie die Registry, nur mit mehr eigenem Code, den man testen und warten muss.

## Folgen

- Gut: Es gibt kein Dual Write, und kein Event geht verloren, weil ein Listener fehlschlägt.
- Schlecht: Das kostet eine zusätzliche Tabelle, einen Schreibzugriff je Event und etwas Latenz, weil Listener erst nach dem Commit laufen.
- Schlecht: Erledigte Einträge wachsen an. Mit den ersten Listenern kommt eine Aufräumregel dazu (`spring.modulith.events.completion-mode` bzw. regelmäßiges Löschen).

## Nachtrag: Neuzustellung und Aufräumen

Mit den ersten Listenern (Eingang, Lesen, Prüfung) sind die beiden offenen Punkte entschieden:

- **Neuzustellung beim Start:** `spring.modulith.events.republish-outstanding-events-on-restart=true`. Offene Einträge gehen nach einem Neustart noch einmal an ihre Listener.
- **Neuzustellung im Betrieb:** Fehlgeschlagene Einträge stellt `plattform` im Takt erneut zu (`FailedEventPublications`, mit Mindestalter). Nach einer Höchstzahl an Versuchen gibt das System auf. Es schreibt dann ein ERROR-Log ohne Werte aus Dateien und zählt `mako.ereignisse.aufgegeben` mit dem Listener als Tag hoch. Daran hängt der Alarm im Monitoring. Ein Klärfall entsteht daraus nicht, weil das ein Betriebsfehler ist und keine fachliche Frage.
- **Aufräumen:** `spring.modulith.events.completion-mode=delete`. Ein erledigter Eintrag wird sofort gelöscht. Die Registry ist reine Outbox. Was fachlich nachvollziehbar bleiben muss, steht in den Tabellen der Module, etwa Eingang, Interchange und Prüfergebnis mit Regelstand.
- **Versandaufträge als Text:** `UtilmdZumVersand`, `ContrlZumVersand` und `AntwortdateiZumVersand` tragen Auftrag, Mandant, Umschlag und die fertig geschriebenen Nachrichten als EDIFACT-Text (ein Interchange mit vorläufigem UNB). Beim Versand liest `edifact` die Nachrichten daraus und schreibt sie mit dem endgültigen UNB samt Datenaustauschreferenz. In der Registry liegt damit kein Objektmodell der EDIFACT-Bibliothek. Eine Änderung an `Utilmd` oder einem anderen Record der Bibliothek macht offene Einträge nach einem Deploy nicht unlesbar. Personendaten stehen weiter im Text, wenn die Nachricht sie enthält.
- **Idempotenz:** Jeder Listener schreibt zuerst seine eigene Zeile mit einem eindeutigen Schlüssel (insert first, `on conflict do nothing`). Gelingt das nicht, ist das Event schon verarbeitet, und der Listener veröffentlicht nichts erneut.

## Nachtrag: Kafka und mehrere Instanzen

Mit dem Lieferantenwechsel verlassen die ersten Ereignisse die Anwendung.

- **Auswahl:** Nach Kafka gehen heute nur `VorgangGestartet` und `VorgangAbgeschlossen` aus `prozesse.api`. Die Messwert-Ereignisse kommen mit dem Messwertimport dazu. Die Auswahl steht in `prozesse/internal/adapter/kafka/VorgangsereignisseNachKafka` als `EventExternalizationConfiguration`, damit `prozesse.api` keine Annotation von Spring Modulith braucht.
- **Topic und Schlüssel:** Topic `mako.vorgaenge.v1`, Schlüssel ist die Vorgangs-ID. Alle Ereignisse eines Vorgangs landen in derselben Partition und kommen dort in ihrer Reihenfolge an.
- **Inhalt:** JSON mit Kennungen und Codes, ohne Namen, Anschriften und Kundennummern. Feldliste, Beispiele und Regeln für Änderungen stehen in [docs/ereignisse/vorgaenge.md](../ereignisse/vorgaenge.md). Ein Vertragstest vergleicht die Serialisierung mit eingecheckten JSON-Dateien.
- **Zustellung mindestens einmal:** Die Externalisierung läuft über dieselbe Registry wie die internen Listener. Ein Ereignis, das Kafka nicht rechtzeitig bestätigt, bleibt offen und wird neu zugestellt. Abnehmer erkennen Wiederholungen am Feld `ereignis`, das jedes Ereignis trägt.
- **Ausfall von Kafka:** Der Producer wartet höchstens 2 s auf Metadaten (`max.block.ms`) und gibt einen Versand nach 30 s auf (`delivery.timeout.ms`, `request.timeout.ms` 10 s). Die App startet auch ohne Kafka. Die Metrik `mako.ereignisse.offen` zählt offene Einträge, die älter als fünf Minuten sind. Daran hängt der Alarm, wenn Kafka länger fehlt.
- **Kein eigener Executor für die Externalisierung:** In Spring Modulith 2.2 läuft `EventExternalizerModuleListener.externalize` mit `propagation = SUPPORTS`, also ohne eigene Transaktion. Während der Producer auf einen fehlenden Broker wartet, hält der Thread keine Datenbankverbindung. Den Status der Publikation setzt Modulith vorher und nachher in eigenen, kurzen Transaktionen. Ein Kafka-Ausfall bindet deshalb nicht den Verbindungspool, und die Kernlistener brauchen keinen Schutz durch einen begrenzten Executor. Ein Limit am gemeinsamen `applicationTaskExecutor` würde sie sogar mit drosseln. `VorgangsereignisseKafkaIT` belegt das: Bei pausiertem Broker hängen 30 Externalisierungen im Versand, und eine eingehende 55002 ist bei drei Verbindungen im Pool trotzdem in wenigen Sekunden zugeordnet. Ändert ein Upgrade die Propagation, schlägt dieser Test an. Dann braucht die Externalisierung einen eigenen, begrenzten Executor. `max.block.ms` steht auf 2 s, damit hängende Versuche schnell als gescheitert gelten und der Neuzustellung übergeben werden.
- **Keine Höchstzahl für Kafka:** Ein Broker-Ausfall ist eine Störung der Infrastruktur, kein fehlerhaftes Ereignis. Die Neuzustellung versucht es mit wachsendem Abstand (Grundabstand 1 min, verdoppelt, höchstens 30 min) und gibt ein Ereignis für Kafka erst nach `mako.ereignisse.externalisierung-aufgeben-nach` auf, Standard ein Tag. Interne Listener geben weiter nach fünf Versuchen auf.
- **Tests:** Außer dem Kafka-Integrationstest schalten alle Tests die Externalisierung ab (`spring.modulith.events.externalization.enabled=false`).
- **Mehrere Instanzen:** Zwei Instanzen können denselben offenen Eintrag gleichzeitig neu einreichen. Das ist zulässig, weil jeder Listener idempotent ist und Kafka-Abnehmer Wiederholungen ohnehin erwarten müssen. Fristen bearbeitet je Zeile nur eine Instanz (`FOR UPDATE SKIP LOCKED`), und eine Datei, die zwei Instanzen abholen, nimmt die Annahme über ihre SHA-256 nur einmal an.
