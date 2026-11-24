# 0008 Mandanten per `@TenantId`

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

dmn-mako arbeitet für mehrere Lieferanten in einer Installation. Jeder Lieferant ist ein Mandant, und kein Mandant darf Vorgänge, Belieferungen oder Fristen eines anderen sehen oder ändern. Die Module `transport`, `edifact`, `pruefung` und `klaerfall` schreiben ihre Tabellen über `JdbcClient` und geben den Mandanten in jeder Abfrage als Parameter mit. Mit dem Lieferantenwechsel kommt in `prozesse` JPA für die Aggregate dazu. Dort soll eine vergessene Bedingung auf `mandant_id` nicht zu einem Datenleck führen.

Den Mandanten kennt das System an drei Stellen: aus dem Eingangskanal einer Datei, aus dem Claim `mandant` eines Tokens und aus der Fristzeile, die der Fristenlauf bearbeitet.

## Entscheidungstreiber

- Eine Abfrage ohne Mandant darf nichts liefern, statt alles.
- Der Mandant gilt für eine ganze Transaktion, er wechselt nicht mittendrin.
- So wenig eigener Sicherheitscode wie möglich, und was es gibt, steht an einer Stelle.
- Jede Abfrage, die den Mandanten nicht automatisch bekommt, ist benannt und getestet.

## Entscheidung

- **Mandant ist die MP-ID** des Lieferanten, 13 Ziffern. Jede Tabelle in `prozesse` hat `mandant_id` mit einem CHECK auf dieses Format. Eine Zeile ohne gültigen Mandanten kann gar nicht entstehen.
- **`@TenantId`:** Jede Entity in `prozesse` hat genau ein Feld mit `@TenantId` auf `mandant_id`. Hibernate setzt es beim Schreiben und hängt die Bedingung an jede Abfrage, auch an `findById`. Eine ArchUnit-Regel prüft, dass jede Entity dieses Feld hat und nur in `adapter/persistenz` liegt.
- **Bindung vor der Transaktion:** Der Mandant steht in einem `ScopedValue` in `plattform :: mandant` (`Mandantenkontext`). Gebunden wird er außen, bevor die Transaktion beginnt:
  - für HTTP im `Mandantenfilter` aus dem Claim `mandant`; ohne gültige MP-ID im Token antwortet die App mit `403`
  - für Ereignisse im Listener aus dem Feld `mandant`, das jedes Ereignis trägt
  - im Fristenlauf je Frist aus deren Zeile
  
  Der `CurrentTenantIdentifierResolver` liest den gebundenen Wert. Bestehende Sessions prüft Hibernate gegen den Mandanten, ein Wechsel innerhalb einer Session fällt also auf.
- **Kein Mandant:** Ist nichts gebunden, liefert der Resolver `-`. Damit sieht eine Abfrage keine Zeile, und jedes Schreiben scheitert am CHECK. Es gibt keinen Wert, der „alle Mandanten“ bedeutet.
- **`JdbcClient` in `prozesse`:** Zwei Zugriffe laufen bewusst an Hibernate vorbei und nehmen den Mandanten als Parameter:
  - `JdbcFristensuche` sucht fällige Fristen über alle Mandanten und gibt zu jeder Frist ihren Mandanten zurück. Bearbeitet wird jede Frist danach mit gebundenem Mandanten.
  - `JdbcZuordnungsauskunft` läuft synchron in der Transaktion von `pruefung`, die keinen Mandanten bindet.
  
  Eine ArchUnit-Regel erlaubt `JdbcClient` in `prozesse` nur in diesen beiden Klassen.
- **Mandantentest:** `MandantentrennungIT` legt Daten für einen Mandanten an und ruft jede Repository-Methode und jeden der beiden JDBC-Zugriffe als anderer Mandant auf. Erwartet wird kein Treffer und keine Änderung. Die Tabelle der Methoden gleicht der Test per Reflexion mit dem Kontext ab. Eine neue Methode ohne Zeile lässt ihn scheitern.

## Verworfene Alternativen

- **Schema je Mandant:** Die Trennung wäre in der Datenbank sichtbar. Aber jede der sieben Flyway-Instanzen müsste je Mandant laufen, die Verbindung müsste je Anfrage auf das richtige Schema geroutet werden, und mandantenübergreifende Läufe wie der Fristenlauf bräuchten eine Schleife über alle Schemas. Für eine Handvoll Mandanten ist das viel Betrieb.
- **Row Level Security in PostgreSQL:** Sie bietet die stärkste Trennung, weil die Datenbank selbst filtert, auch bei einem Fehler in der Anwendung. Dafür muss jede Transaktion den Mandanten per `SET LOCAL` setzen, was mit einem Verbindungspool sorgfältig gemacht werden muss. Jede Tabelle braucht eine Policy, und mandantenübergreifende Jobs brauchen eine eigene Rolle oder eine Policy-Ausnahme. Fehler in den Policies fallen erst im Betrieb auf, und Tests müssen gegen die echte Datenbank laufen, um sie zu sehen.

Der Kompromiss: Die Trennung liegt in der Anwendung, an einer Stelle gebunden und vollständig getestet. Row Level Security bleibt als zweite Linie möglich, weil jede Tabelle schon `mandant_id` hat.

## Folgen

- **Gut:**
  - Eine vergessene Bedingung in einer JPA-Abfrage ist kein Leck, Hibernate setzt sie immer.
  - Ohne gebundenen Mandanten sieht und schreibt der Code nichts.
  - Die Ausnahmen sind benannt, und ein Test hält sie vollständig.
- **Schlecht:**
  - Die Trennung hängt an der Anwendung. Ein Zugriff mit einer anderen Datenbankrolle oder per Hand an der Datenbank sieht alle Mandanten.
  - Die Module mit `JdbcClient` müssen den Mandanten weiter selbst in jede Abfrage schreiben.
  - `@TenantId` ist eine Hibernate-Funktion. Ein Wechsel des JPA-Anbieters müsste die Filterung neu lösen.
