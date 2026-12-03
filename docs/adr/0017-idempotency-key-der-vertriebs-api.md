# 0017 Idempotency-Key der Vertriebs-API

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

Ein Vertriebssystem meldet über `POST /api/vertrieb/lieferanmeldungen` eine Belieferung an. Läuft die Anfrage in eine Zeitüberschreitung, weiß der Aufrufer nicht, ob sie angekommen ist. Er wiederholt sie. Ohne Schutz entstünde eine zweite Anmeldung, oder er bekäme einen Fehler, obwohl seine erste Anfrage erfolgreich war.

Eine zweite offene Anmeldung für dieselbe Marktlokation und denselben Beginn verhindert ein partieller Unique-Index schon. Er beantwortet die Wiederholung aber mit `409`, und der Aufrufer kann eine Wiederholung nicht von einem echten Konflikt mit einer fremden Anmeldung unterscheiden.

## Entscheidungstreiber

- Eine Wiederholung bekommt dieselbe Antwort wie die erste Anfrage, mit derselben ID.
- Ein Schlüssel, der für etwas anderes wiederverwendet wird, fällt auf und wird nicht still akzeptiert.
- Die Aufbewahrung ist begrenzt, die Tabelle wächst nicht ohne Ende.

## Entscheidung

- **Pflicht:** `POST` verlangt den Header `Idempotency-Key` mit einer UUID. Fehlt er, antwortet die App mit `400` und dem Problemtyp `/probleme/eingabe`.
- **Fingerabdruck:** Zum Schlüssel speichert die App die SHA-256 über den Inhalt der Anfrage als JSON mit alphabetisch sortierten Feldern. Die Reihenfolge der Felder im Original ändert den Fingerabdruck also nicht.
- **Gleicher Schlüssel, gleicher Inhalt:** Die App legt nichts neu an und antwortet wie beim ersten Mal mit `202` und derselben `Location`.
- **Gleicher Schlüssel, anderer Inhalt:** `422` mit dem Problemtyp `/probleme/idempotency-key`. Die erste Anmeldung bleibt unverändert.
- **Speicher:** Tabelle `prozesse.api_anfrage` mit Mandant, Schlüssel, Fingerabdruck, Vorgang und Zeitpunkt. Der Schlüssel ist je Mandant eindeutig, zwei Mandanten können denselben Schlüssel verwenden, ohne sich zu stören.
- **Aufbewahrung:** 24 Stunden. Ein Job löscht täglich um 03:15 deutscher Zeit alle älteren Einträge. Danach gilt ein alter Schlüssel als neu, der Unique-Index schützt dann weiter vor einer zweiten offenen Anmeldung.
- **Gleichzeitige Wiederholung:** Kommen beide Anfragen gleichzeitig an, sehen beide noch keinen Eintrag. Die zweite scheitert an einem Unique-Constraint, je nach Lage an `ein_vorgang_je_schluessel`, `eine_marktlokation_je_malo` oder `ein_offener_lieferbeginn`. PostgreSQL meldet den Konflikt erst, wenn die erste Transaktion committet ist. Der Controller ruft `annehmen` deshalb nach einer `DataIntegrityViolationException` genau einmal in einer neuen Transaktion auf. Dann ist der Schlüssel der ersten Anfrage sichtbar. Gleicher Inhalt ergibt `202` mit derselben `Location`, anderer Inhalt `422`. Ein anderer Schlüssel für dieselbe Marktlokation und denselben Beginn ergibt `409`. Sperren im Speicher gibt es nicht, sie hülfen bei mehreren Instanzen nicht.
- **Constraint-Namen:** Scheitert auch der zweite Versuch, bildet `Vertriebsprobleme` nur `ein_offener_lieferbeginn` auf `409` ab. Jede andere Verletzung bleibt ein `500`. Den Namen liest die App aus `org.hibernate.exception.ConstraintViolationException#getConstraintName`. Hibernate 7.4 holt ihn im `PostgreSQLDialect` aus dem Meldungstext (`constraint "…"`). Das setzt englische Servermeldungen voraus (`lc_messages`), wie im offiziellen Postgres-Image.

## Verworfene Alternativen

- **Schlüssel optional:** Ein Aufrufer, der ihn weglässt, bekäme bei einer Wiederholung doch wieder `409` und wüsste nicht, ob seine Anfrage durchkam. Ein Schutz, den man vergessen kann, schützt im entscheidenden Fall nicht.
- **Nur der fachliche Schlüssel (MaLo und Beginn):** Er verhindert die doppelte Anmeldung, beantwortet die Wiederholung aber mit `409` statt mit der ersten Antwort. Eine Wiederholung und ein echter Konflikt sähen für den Aufrufer gleich aus.

## Folgen

- **Gut:**
  - Ein Aufrufer kann jede Anfrage gefahrlos wiederholen, solange er denselben Schlüssel mitschickt.
  - Ein Fehler beim Aufrufer, der einen Schlüssel für eine andere Anmeldung wiederverwendet, fällt mit `422` auf.
- **Schlecht:**
  - Jeder Aufrufer muss einen Schlüssel erzeugen und für Wiederholungen aufheben.
  - Eine Wiederholung nach mehr als 24 Stunden ist wieder eine neue Anfrage.
