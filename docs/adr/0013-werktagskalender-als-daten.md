# 0013 Werktagskalender als Daten je Jahr

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Fristen der Marktkommunikation zählen in Werktagen, nicht in Kalendertagen. Beim Lieferantenwechsel nach LFW24 hängt fast jeder Schritt an einer Stichzeit am ersten Werktag nach dem Tag des Empfangs. Rechnet das System einen Tag falsch, verpasst es eine Frist, der Netzbetreiber lehnt ab, und die Belieferung beginnt später.

Laut GPKE Teil 1 (Glossar) und den Allgemeinen Festlegungen 6.1d (S. 111) ist ein Werktag jeder Tag, der kein Samstag, Sonntag oder gesetzlicher Feiertag ist. Dabei gilt:

- Ist ein Tag in einem einzigen Bundesland Feiertag, gilt er bundesweit als Feiertag.
- Der 24.12. und der 31.12. gelten immer als Feiertage.

Der BDEW veröffentlicht dazu einen Kalender, der zusätzlich einmalige Sondertage enthält. 2025 waren das der 08.05. (Tag der Befreiung, nur in Berlin) und der 06.06. (Sonderfeiertag zur Einführung von LFW24).

## Entscheidungstreiber

- Sondertage lassen sich nicht berechnen, sie werden festgelegt.
- Jede Abweichung vom BDEW-Kalender soll in einem Diff sichtbar sein, nicht in einer Formel versteckt.
- Ein Jahr ohne Daten darf nie still als „lauter Werktage“ gelten.

## Entscheidung

- **Daten:** Je Jahr eine Datei unter `mako-kalender/src/main/resources/werktage/<Jahr>.txt` mit einer Zeile je Nicht-Werktag, `JJJJ-MM-TT;Bezeichnung`. Gewöhnliche Wochenenden stehen nicht darin, Feiertage am Wochenende schon, damit die Datei mit dem BDEW-Kalender vergleichbar bleibt. Ostern und die davon abhängigen Tage stehen als Datum in der Datei, nicht als Formel im Code. Welche Jahre es gibt, steht in `werktage/jahre.txt`, weil sich Ressourcen in einem Jar ohne Classpath-Scanning nicht auflisten lassen. Ein Test prüft, dass dieser Index genau die vorhandenen Dateien nennt.
- **Prüfung beim Start:** Jedes Datum gehört zum Jahr der Datei, es gibt keine Dubletten, und 01.01., 24.12., 25.12., 26.12. und 31.12. sind vorhanden. Sonst startet die Anwendung nicht.
- **Domain:** `Werktagskalender` in der Bibliothek `mako-kalender` (Paket `de.dmnsoftware.kalender`) ist reines Java ohne Spring. Es ist eine eigene Bibliothek, weil `pruefung` und `prozesse` den Kalender beide brauchen und `pruefung` nicht von `prozesse` abhängen darf (ADR 0002). Die Spring-Bean stellt `plattform` bereit. Der Kalender beantwortet:
  - ob ein Tag ein Werktag ist
  - den nächsten Werktag
  - n Werktage später, wobei n = 0 den Tag selbst ergibt und negative Werte abgelehnt werden
  - den letzten Werktag davor
  - welcher Kalendertag in `Europe/Berlin` zu einem Zeitpunkt gehört

  Fragt jemand ein Jahr ab, für das keine Datei existiert, wirft der Kalender `KalenderjahrFehlt`. Das gilt auch für n = 0 und wenn eine Rechnung über den Jahreswechsel hinausläuft.
- **Stand der Daten:**
  - 2025 stammt aus dem BDEW-Feiertagskalender GPKE/GeLi Gas 2025, Version 1.4. Ein Test vergleicht alle 18 Nicht-Werktage an Wochentagen mit diesem Kalender.
  - 2026 und 2027 folgen der Regel oben, angewandt auf die Feiertagsgesetze der Länder. Einen BDEW-Kalender für diese Jahre gab es zum Zeitpunkt der Entscheidung nicht. Mögliche Sondertage fehlen deshalb.

Beispiele, die Tests festhalten:

- 23.12.2026 plus ein Werktag ist der 28.12.2026, weil 24.12. bis 27.12. keine Werktage sind.
- 30.12.2026 plus ein Werktag ist der 04.01.2027, weil 31.12. und 01.01. Feiertage sind und danach das Wochenende folgt.
- 2027 fallen Frauentag (08.03., Berlin und Mecklenburg-Vorpommern), Weltkindertag (20.09., Thüringen) und Allerheiligen (01.11.) auf Wochentage. Ein Kalender, der nur bundesweite Feiertage kennt, würde diese drei Tage falsch als Werktage führen.
- Der Kalendertag zählt in deutscher Zeit: 30.12.2026 um 22:30 UTC ist in Berlin noch der 30.12. (23:30 Uhr), um 23:00 UTC beginnt der 31.12.

## Verworfene Alternativen

- **Feiertage berechnen** (Osterformel plus feste Tage): Das deckt Sondertage nicht ab, und eine Änderung eines Landesgesetzes würde erst durch einen Codefehler auffallen.
- **Bibliothek für Feiertage**, etwa Jollyday: Sie kennt Feiertage je Land oder Region, aber nicht die Regel der Marktkommunikation („ein Land genügt“, 24.12. und 31.12.) und keine BDEW-Sondertage.
- **Kalender in der Datenbank:** Das ist ein Mehrwert erst, wenn Fachanwender den Kalender pflegen sollen. Heute ist ein Review im Repository der bessere Weg.

## Folgen

- Gut: Jede Änderung am Kalender ist ein kleiner Diff, und ein Test vergleicht ihn gegen das Original.
- Schlecht: Jedes Jahr muss jemand die Datei für das übernächste Jahr anlegen und mit dem BDEW-Kalender abgleichen, sobald dieser erscheint. Fehlt die Datei, scheitern Fristrechnungen in das neue Jahr. Ab dem 30.12.2027 ist das ohne `2028.txt` der Fall. Wie ein Vorgang darauf reagiert, also mit einem Klärfall und einem Alarm, legt der Lieferantenwechsel fest.
