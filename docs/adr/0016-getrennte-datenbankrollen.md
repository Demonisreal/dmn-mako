# 0016 Getrennte Datenbankrollen für Migration und Anwendung

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

Bisher verband sich die Anwendung mit einem einzigen Datenbanknutzer, der zugleich die Tabellen anlegte. Damit konnte jeder Fehler und jede eingeschleuste SQL-Anweisung im laufenden Betrieb Tabellen ändern, löschen oder leeren. Mehrere Tabellen dürfen aber nur wachsen: der Verlauf eines Vorgangs (`prozesse.vorgang_schritt`), Klärfälle mit ihren Einträgen und das Audit-Log. Solange die Anwendung Eigentümerin dieser Tabellen ist, steht „nur anfügen“ bloß im Code.

## Entscheidungstreiber

- Was nur wachsen darf, sichert die Datenbank, nicht die Disziplin des Codes.
- Die laufende Anwendung braucht kein DDL.
- Die Flyway-Historie kann die Anwendung nicht umschreiben.
- Tests dürfen weiter jede Tabelle vor einem Fall leeren.

## Entscheidung

- **Zwei Rollen:** `mako_migration` ist Eigentümerin der Datenbank und aller Schemas, `mako_app` hat nur Zugriff auf Daten. Keine der beiden ist Superuser oder darf Rollen und Datenbanken anlegen. Angelegt werden sie beim ersten Start von PostgreSQL in `deploy/postgres/01-mako-app.sh`.
- **Flyway als Eigentümerin:** Alle sieben Flyway-Instanzen migrieren als `mako_migration` (`mako.flyway.user` und `mako.flyway.password`). Die Anwendung verbindet sich als `mako_app`.
- **Rechte für neue Tabellen:** Standardrechte von `mako_migration` geben `mako_app` `USAGE` auf neue Schemas, `SELECT`, `INSERT`, `UPDATE` und `DELETE` auf neue Tabellen und `USAGE` auf Sequenzen. Eine Migration muss dafür nichts tun.
- **Nur anfügen:** Tabellen, die nur wachsen dürfen, nehmen `mako_app` in ihrer Migration `UPDATE`, `DELETE` und `TRUNCATE` wieder weg (`revoke`). `vorgang_schritt` hat zusätzlich einen Trigger, der jedes Ändern und Löschen ablehnt.
- **Audit-Log:** `klaerfall.audit_log` schreibt nur der Trigger `audit_eintragen()`. Die Funktion läuft als `security definer` mit der Eigentümerin `mako_migration`, `mako_app` hat auf die Tabelle kein `INSERT`. Wer die Verbindung der Anwendung übernimmt, kann also keine Einträge mit beliebigem Mandanten, Inhalt oder Urheber anlegen. Den Urheber (`wer`) liest der Trigger weiter aus der Sitzungsvariablen `mako.benutzer`. Die kann die Anwendung setzen, ein echter Eintrag lässt sich so einem anderen Nutzer zuschreiben. Das steht als offener Punkt in `docs/FORTSCHRITT.md`.
- **Flyway-Historie:** Ein Callback nach jeder Migration nimmt `mako_app` `INSERT`, `UPDATE` und `DELETE` auf `flyway_schema_history` weg. Lesen bleibt erlaubt.
- **Tests:** Der PostgreSQL-Container der Tests legt beide Rollen mit demselben Skript an. Das Leeren vor jedem Fall läuft als `mako_migration` mit `TRUNCATE`, damit auch die Tabellen leer werden, die nur wachsen dürfen. Gerät das `TRUNCATE` in einen Deadlock mit einem noch laufenden Listener, wiederholt die Testumgebung es bis zu dreimal.
- **Rechtetest:** `RechteIT` prüft als `mako_app`, dass keine Rolle Superuser ist, dass Datenbank und Schemas der Migrationsrolle gehören, dass `mako_app` weder DDL noch `TRUNCATE` darf, dass neue Tabellen für sie lesbar und beschreibbar sind, dass sie die Flyway-Historie nur lesen kann, dass sie in den Tabellen, die nur wachsen dürfen, nichts ändert oder löscht, und dass sie ins Audit-Log nur über den Trigger schreibt.

## Verworfene Alternativen

- **Eine Rolle, „nur anfügen“ im Code:** Jeder Fehler und jede eingeschleuste Anweisung könnte den Verlauf trotzdem ändern. Ein Audit-Log, das sich ändern lässt, belegt nichts.
- **Trigger statt Rechte:** Ein Trigger auf `UPDATE` und `DELETE` greift bei `TRUNCATE` nicht, und die Eigentümerin der Tabelle kann ihn abschalten. Er ergänzt die Rechte, ersetzt sie aber nicht.
- **Migration beim Deployment in einem eigenen Schritt:** Das trennt die Rollen auch, braucht aber einen zweiten Prozess im Deployment. Hier reicht eine zweite Verbindung beim Start.

## Folgen

- **Gut:**
  - Die laufende Anwendung kann keine Tabelle anlegen, ändern oder leeren.
  - Was nur wachsen darf, ist in der Datenbank gesichert und durch einen Test belegt.
- **Schlecht:**
  - Die Anwendung braucht zwei Zugangsdaten, auch wenn sie das Passwort der Migrationsrolle nur beim Start nutzt. Wer die Konfiguration der laufenden Anwendung liest, kennt beide.
  - Jede neue Tabelle, die nur wachsen darf, braucht ihr eigenes `revoke` in der Migration. Vergisst man es, fällt das erst auf, wenn `RechteIT` die Tabelle in seine Liste aufnimmt.
