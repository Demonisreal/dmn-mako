# 0011 Anmeldung über Keycloak

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Das Cockpit hat drei Rollen: Sachbearbeitung, Teamleitung und Admin. Dazu kommt die Vertriebs-API für andere Systeme. Bei Energieversorgern läuft die Anmeldung fast immer über einen zentralen Identity Provider und nicht über eine eigene Nutzerverwaltung in jeder Anwendung.

## Entscheidungstreiber

- so wenig eigener Sicherheitscode wie möglich
- Standardprotokolle (OpenID Connect, OAuth 2.0), die ein Kunde gegen seinen eigenen Provider tauschen kann
- Rollen kommen aus dem Token, nicht aus der Datenbank der App

## Entscheidung

Keycloak 26.8 stellt die Tokens aus, die App ist ein OAuth2 Resource Server.

- **Realm `mako`** mit den Realm-Rollen `sachbearbeitung`, `teamleitung` und `admin`. Springs `JwtAuthenticationConverter` bekommt einen eigenen `RollenKonverter`, der aus `realm_access.roles` die Spring-Rollen `ROLE_sachbearbeitung` usw. macht. Andere Rollen im Token, etwa Keycloaks `default-roles-mako`, werden ignoriert.
- **Clients:**
  - `mako-app` ist die Audience. Die App nimmt nur Tokens an, deren `aud` `mako-app` enthält. Ein Token, das für eine andere Anwendung im selben Realm ausgestellt wurde, gilt hier nicht.
  - `mako-cockpit` ist ein öffentlicher Client für die Angular-App mit Authorization Code und PKCE.
  - `mako-lokal-test` erlaubt Direct Access Grants, also Benutzername und Passwort direkt gegen ein Token. Er existiert nur für lokale Tests und `make token`. In einer Umgebung mit echten Nutzern gehört er nicht in den Realm.
- **Prüfung jedes Tokens:** Signatur über die Schlüssel von Keycloak, Issuer, Audience `mako-app` und Ablauf. Issuer und `exp` sind Pflicht: Fehlt `issuer-uri` in der Konfiguration, startet die App nicht, und ein Token ohne `exp` wird abgewiesen, statt unbegrenzt zu gelten. Abgewiesene Anfragen bekommen nur `401` mit `WWW-Authenticate: Bearer`, ohne Angabe, welche Prüfung gescheitert ist. Den Grund schreibt der Logger `de.dmnsoftware.mako.plattform.SecurityConfig` auf DEBUG, im Normalbetrieb also gar nicht.
- **Zustandslos:** keine HTTP-Session, CSRF-Schutz aus. CSRF schützt Cookies, die der Browser von selbst mitschickt. Ein Bearer-Token schickt er nicht von selbst, und ohne Abschaltung würde der CSRF-Filter bei jedem `POST` doch eine Session anlegen.
- **Metadaten:** Spring Security 7 veröffentlicht unter `/.well-known/oauth-protected-resource` Angaben zur geschützten Ressource (RFC 9728), und der Endpunkt lässt sich nicht abschalten. Er nennt deshalb korrekte Werte: Keycloak als Autorisierungsserver und keine an Zertifikate gebundenen Tokens.
- **Regeln:** Standard ist verweigert (`denyAll()`). Freigegeben sind nur `/actuator/health/**` und `/actuator/info`. Jeder neue Endpunkt braucht eine ausdrückliche Rolle, und ein Rollenmatrix-Test prüft das, sobald es Endpunkte gibt.
- **Issuer im Compose-Netz:** Ein Token, das am Host geholt wird, trägt als Issuer die Adresse, unter der Keycloak erreicht wurde. Die App im Compose-Netz erreicht Keycloak aber unter `keycloak:8080`. Deshalb läuft Keycloak mit festem `KC_HOSTNAME=http://localhost:8080`, und jedes Token trägt diesen Issuer. Die App prüft `issuer-uri=http://localhost:8080/realms/mako` und holt die Schlüssel über `jwk-set-uri` direkt im Compose-Netz. In einer echten Umgebung zeigen beide auf denselben öffentlichen Namen.
- **Härtung des Realms:** keine Offline-Tokens für die öffentlichen Clients (Scope `offline_access` nicht zugewiesen), Refresh-Tokens werden bei jeder Nutzung ersetzt, Passwortrichtlinie `length(12) and notUsername`, Login-Events werden 7 Tage aufbewahrt.
- **Testnutzer:** drei Nutzer mit Passwörtern der Form `nur-lokal-…`, klar als Testwerte erkennbar. Integrationstests brauchen Keycloak nicht. Sie erzeugen zur Laufzeit ein RSA-Schlüsselpaar und signieren ihre Tokens selbst.

## Verworfene Alternative: eigene Anmeldung wie in dmn-zeit

[dmn-zeit](https://github.com/Demonisreal/dmn-zeit) ist ein anderes Projekt des Autors (Zeiterfassung und Rechnungen mit NestJS und PostgreSQL). Dort liegen Nutzer, Passwort-Hashes und Sitzungen in der eigenen Datenbank. Das ist volle Kontrolle, aber auch voller Aufwand: Passwortregeln, Sperren nach Fehlversuchen, Zurücksetzen, später Zwei-Faktor. Bei Kunden aus der Energiewirtschaft ist ein zentraler Provider die Regel. Eine eigene Anmeldung müsste dort ohnehin ersetzt werden.

## Folgen

- Gut: kein eigener Code für Passwörter und Sitzungen. Der Provider lässt sich tauschen, solange er OIDC spricht.
- Schlecht: Ein weiterer Dienst muss laufen und braucht Speicher: Im Compose-Stack belegte Keycloak 26.8.2 nach dem Start mit importiertem Realm 593 MiB (`docker stats`, 2026-11-23, Laptop mit 15 GB RAM), mehr als App, Simulator und PostgreSQL zusammen.
- Schlecht: Ohne erreichbaren Keycloak kann sich niemand anmelden. Ob schon ausgestellte Tokens dann noch angenommen werden, hängt davon ab, ob die App die Schlüssel noch im Speicher hat. Darauf verlassen wir uns nicht.

## Nachtrag: Vertrieb und Mandant im Token

Mit der Vertriebs-API kommen ein maschineller Zugang und der Mandant als Claim dazu.

- **Rolle `vertrieb`:** neue Realm-Rolle. Der `RollenKonverter` macht daraus `ROLE_vertrieb`.
- **Client `mako-vertrieb`:** vertraulicher Client mit Client Credentials, ohne Authorization Code. Ein Vertriebssystem ist eine Maschine, kein Mensch. Sein Service-Account hat die Rolle `vertrieb`, ein Protocol Mapper schreibt den Mandanten fest als Claim `mandant` ins Access Token.
- **Mandant für Mitarbeiter:** Die Nutzer `sachbearbeitung`, `teamleitung` und `admin` tragen ihren Mandanten als Nutzerattribut `mandant`. `mako-cockpit` und `mako-lokal-test` übernehmen es als Claim `mandant` ins Access Token.
- **Mandantenfilter:** Für jede Anfrage unter `/api/` liest der `Mandantenfilter` den Claim `mandant`. Er muss eine MP-ID aus 13 Ziffern sein, sonst antwortet die App mit `403`. Der Mandant gilt dann für die ganze Anfrage, und jede Abfrage der Anfrage sieht nur seine Zeilen.
- **Regeln:** Neben den Actuator-Endpunkten ist nur `/api/vertrieb/**` für angemeldete Nutzer offen, alles andere bleibt `denyAll()`. Welche Rolle welchen Endpunkt nutzen darf, steht je Methode mit `@PreAuthorize`: anmelden nur `vertrieb`, den Stand abfragen `vertrieb`, `sachbearbeitung` und `teamleitung`. `RollenmatrixIT` liest alle Endpunkte aus dem `RequestMappingHandlerMapping` und prüft für jeden und jede Rolle den erwarteten Status. Ein Endpunkt ohne Zeile in der Tabelle lässt den Test scheitern.
- **Schnittstellenbeschreibung:** `/v3/api-docs` verlangt ein Token, im Profil `local` ist sie offen.
