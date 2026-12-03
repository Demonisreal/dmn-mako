# 0014 Antworten auf eingehende Dateien

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Wer eine EDIFACT-Datei empfängt, muss dem Absender fristgerecht antworten: mit einer CONTRL auf der Syntaxebene und mit einer APERAK für die Verarbeitbarkeit des Inhalts. Welche Antwort wann zu senden ist, regeln drei Dokumente:

- das AHB CONTRL
- das AHB APERAK 1.1
- die Allgemeinen Festlegungen 6.1d

Ursprünglich sollte jede eingehende Datei eine CONTRL als Empfangsbestätigung bekommen und jede Nachricht eine eigene APERAK. Das widerspricht den Quellen für die Sparte Strom:

- In der Sparte Strom ist die CONTRL nur eine Syntaxfehlermeldung (UCI 0083 = 4). Eine positive Empfangsbestätigung (0083 = 7) gibt es nur im Gas (AHB CONTRL Kap. 2.4).
- Auf jeden Geschäftsvorfall folgt genau eine Rückmeldung, 312 oder 313. Fehlerhafte Geschäftsvorfälle werden in einer APERAK zusammengefasst, Anerkennungen ebenfalls (AHB APERAK Kap. 2.1.5 und 2.2.1). Mehrere APERAK in einer Datei sind nur mit BGM 312 zulässig (AF Kap. 2.10).

Das System folgt den Quellen.

## Entscheidungstreiber

- Eine falsche CONTRL lehnt die ganze Datei beim Absender ab, eine fehlende Antwort löst bei ihm eine Fristverletzung aus. Beides ist teurer als ein Klärfall bei uns.
- Jede Antwort muss sich auf eine Regel mit Fundstelle zurückführen lassen.
- Fälle, für die die Quellen keine Antwort vorsehen, dürfen nicht still verschwinden.

## Entscheidung

Geprüft wird in dieser Reihenfolge:

1. Hülle
2. Formatversion
3. Prüfidentifikator und Struktur je Nachricht
4. AHB je Geschäftsvorfall

Ein Geschäftsvorfall ist bei UTILMD der Vorgang (ab IDE), bei MSCONS die Nachricht (AF Glossar).

### Je Eingang

| Eingang | Antwort |
|---|---|
| Datei größer als `mako.eingang.hoechstgroesse` | wird nicht angenommen, der Kanal erfährt es |
| dieselbe Datei noch einmal (gleiche SHA-256) | keine |
| Lesen dauert zu lange oder scheitert, Nachricht größer als 4 MiB | keine Antwort, Klärfall mit CONTRL-Frist |
| UNB 0004, 0010 oder 0020 fehlt oder ist ungültig | keine CONTRL, weil sie nicht adressierbar wäre (AHB CONTRL 2.2.2.1); Klärfall |
| Eingang ist selbst eine CONTRL | nie eine Antwort (AHB CONTRL 2.2.2.2), auch nicht bei Dublette, fremdem Empfänger oder Fehlern im UNB; mit Fehlern Klärfall. Erkannt wird sie am Typ der ersten UNH. |
| gleiche Absenderreferenz, anderer Inhalt | CONTRL UCI 26 |
| Syntaxfehler beim Lesen | CONTRL auf der Ebene des Fehlers |
| Empfänger im UNB gehört nicht zum Mandanten | CONTRL UCI 7 |
| Hüllregel der AF verletzt (mehrere UTILMD-Nachrichten, gemischte Typen, mehrere APERAK 313) | keine CONTRL, weil die Regel aus den AF stammt und nicht aus der Syntaxprüfung; Klärfall |
| Formatversion unbekannt | CONTRL UCM 12 |
| Prüfidentifikator fehlt bzw. ist für den Typ ungültig | CONTRL UCS 13 bzw. UCD 12 |
| eingehende APERAK ohne Syntaxfehler | keine Antwort |
| gültiger Prüfidentifikator, Empfängerrolle ist nicht Lieferant | APERAK 313 Z31 |
| Empfängerrolle Lieferant, aber keine hinterlegte Prüfschablone | keine automatische Antwort, Klärfall |
| Fehler im Kopf einer UTILMD | eine APERAK 313 für die Nachricht ohne Vorgangsbezug |
| AHB-Fehler in Geschäftsvorfällen | eine APERAK 313 je Eingangsdatei, je Fehler ein ERC-Block mit Fehlerort und Vorgangsbezug |
| fehlerfreie Geschäftsvorfälle | je Geschäftsvorfall eine APERAK 312, zusammen in einer Datei |
| Prüfung dauert länger als `mako.pruefung.pruefzeit` | keine Antwort, Klärfall |

Je Eingangsdatei entstehen so höchstens zwei Antwortdateien.

Lesart: Trägt eine UTILMD dieselbe Vorgangsnummer (IDE+24) in mehreren Vorgängen, gehen diese Vorgänge in die Klärung (Klärfall VORGANGSNUMMER_DOPPELT, hohe Priorität). Es gibt keine APERAK und keine Verarbeitung. Das MIG UTILMD S2.2 (S. 42, Bemerkung zu IDE) verlangt eine datei- und nachrichtenübergreifend eindeutige Vorgangsnummer. Das APERAK-AHB 1.1 nennt dafür aber keinen Fehlercode, und einen unpassenden wollen wir nicht senden. Ohne diese Regel ließe sich über eine doppelte Nummer ein abgelehnter Vorgang unter der Nummer eines angenommenen verarbeiten. Die Verarbeitung wählt den Vorgang deshalb außerdem über die geprüfte Position und bricht ab, wenn die Nummer dort nicht passt.

Lesart: „Nicht sortenrein“ bei MSCONS heißt hier, dass die Nachrichten einer Datei verschiedene Prüfidentifikatoren tragen. Die AF sagen nicht ausdrücklich, woran sich die Sorte bemisst.

Der Absender jeder ausgehenden Datei ist eine Marktpartner-ID des Mandanten, auch wenn die eingehende Datei an eine fremde ID adressiert war (UCI 7).

Eine eingehende CONTRL gehört zu einer unserer Dateien, wenn ihr UCI die Datenaustauschreferenz und den Absender dieser Datei nennt und ihr UNB-Absender der Empfänger dieser Datei ist. Ohne die letzte Bedingung könnte jeder Partner eines Kanals mit einer geratenen Referenz die Anmeldungen des Mandanten bei anderen Netzbetreibern zurückweisen, die Referenzen sind fortlaufend. Eine CONTRL, die nach diesen Regeln zu keiner Datei passt, bleibt ohne Wirkung auf einen Vorgang.

### Fehlercodes

- **Umfang einer CONTRL:** Je Nachricht meldet sie höchstens 99 Segment- und Datenelementfehler. Danach sammelt die Prüfung nicht weiter, die Nachricht ist ohnehin abgelehnt. Das ist eine Lesart. Die Quellen nennen keine Obergrenze, aber eine CONTRL, die selbst die Segmentgrenze sprengt oder den Speicher füllt, hilft niemandem.
- **CONTRL:** DE0085 hängt von der Ebene ab, auf der der Fehler liegt (UCI, UCM, UCS, UCD). Jede Ebene erlaubt nur bestimmte Codes. Fehlt für einen Grund auf einer Ebene ein passender Code, gilt der nächstliegende. Diese Fälle sind als Lesart markiert. Ein Property-Test prüft, dass jede Kombination aus Grund und Ebene einen erlaubten Code liefert.
- **APERAK:** Jede Verstoßart hat genau einen Fehlercode. Wo der Fehler sitzt, steht in SG5 FTX+Z02. Z34 nennt die Segmente des Intervalls stattdessen in SG4 FTX+ABO, wie es das AHB APERAK vorgibt. Die Zuordnung steht als Daten in `regeln/<stand>/fehler/aperak.yaml`.

  | Verstoß | ERC |
  |---|---|
  | Pflichtangabe fehlt, zu wenige Wiederholungen | Z29 |
  | Format | Z35 |
  | Code nicht erlaubt | Z39 |
  | Paket überschritten | Z38 |
  | zu viele Wiederholungen | Z40 |
  | Zeitangabe unplausibel | Z41 |
  | interne Referenz | Z21 |
  | Zeitintervall negativ | Z34 |
  | Prüfidentifikator wird in unserer Rolle nicht verarbeitet | Z31 |

### Fristen

Ist der Nachrichtentyp einer Datei nicht bekannt, gilt die strengere Frist der UTILMD. Klärfälle bekommen die Frist, die die Antwort gehabt hätte: Fälle auf Dateiebene die CONTRL-Frist, Geschäftsvorfälle die APERAK-Frist.

Gerechnet wird in deutscher Zeit, gespeichert in UTC.

| Antwort | UTILMD | andere Typen |
|---|---|---|
| CONTRL | 15 Minuten, bei Eingang am Samstag 6 Stunden | 6 Stunden |
| APERAK | 45 Minuten, bei Eingang am Samstag bis Sonntag 12:00 | nächster Werktag 12:00 |

- **Formatumstellung:** Rund um den Stichtag einer Umstellung (vom 30.09. 18:00 bis 02.10. 00:00, zum 01.04. entsprechend) sind Fristüberschreitungen hinzunehmen (AHB APERAK Kap. 2.4.1). Das System wertet eine Überschreitung in diesem Fenster nicht als Fehler.
- **Sonn- und Feiertage:** Die Samstagsregel nennt das AHB nur für Samstage. Für Eingänge an Sonn- und Feiertagen gibt es keine eigene Regel, also gilt die normale Frist. Das ist eine Lücke in der Quelle, kein bewusster Ausschluss.

### Zuordnungsprüfung

Nach der AHB-Prüfung kommt die Zuordnung zu einem Vorgang (AHB APERAK Kap. 2.1.3). Die Prüfung fragt sie über einen Port ab, den der Lieferantenwechsel bedient. Unbekannte Vorgänge ergeben Z33.

## Verworfene Alternativen

- **CONTRL als Empfangsbestätigung für jede Datei:** Eine solche positive CONTRL ist in der Sparte Strom nicht vorgesehen.
- **Eine APERAK je Nachricht:** Das widerspricht der Bündelung nach AHB APERAK 2.1.5 und 2.2.1 und den Hüllregeln der AF.
- **CONTRL bei verletzten Hüllregeln der AF:** Die CONTRL meldet Syntaxfehler nach dem AHB CONTRL. Eine Hüllregel der AF ist keiner. Eine CONTRL würde zudem die ganze Datei ablehnen.

## Folgen

- **Gut:** Jede Antwort hat eine Fundstelle. Fälle ohne vorgesehene Antwort enden als Klärfall mit Frist, statt still liegen zu bleiben.
- **Schlecht:**
  - Für Lieferanten-PIDs ohne Prüfschablone läuft die APERAK-Frist von Hand.
  - Die CONTRL-Regeln stützen sich auf die Konsultationsfassung der CONTRL-MIG 2.0b. Ändert sich die endgültige Fassung, ändern sich die Daten unter `regeln/`.
  - Den Absender im UNB glaubt die Prüfung, solange der Eingangskanal ihn nicht bestätigt. Ein Kanal, über den jemand fremde Absender eintragen kann, ließe ihn Referenzen anderer verbrauchen (UCI 26) oder Antworten an Dritte auslösen. Deshalb muss jeder echte Eingangskanal (AS4, Verzeichnis) an die Absender gebunden sein, die über ihn liefern dürfen. Eine Datei mit einem anderen Absender wird dann zum Klärfall.
