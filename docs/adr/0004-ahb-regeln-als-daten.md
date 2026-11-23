# 0004 AHB-Regeln als versionierte Daten

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

Jede eingehende UTILMD und MSCONS muss gegen ihr Anwendungshandbuch (AHB) geprüft werden, bevor sie verarbeitet oder beantwortet wird. Ein AHB legt je Prüfidentifikator (PID) fest, welche Segmentgruppen, Segmente, Datenelemente und Codes Pflicht, Soll oder Kann sind. Viele Angaben gelten nur unter Bedingungen wie `X [931] ∧ [932] [490]`. Die BDEW veröffentlicht neue Fassungen in der Regel zum 1. April und zum 1. Oktober. Konsolidierte Lesefassungen mit Fehlerkorrekturen kommen auch ohne Formatwechsel.

Prüft das System falsch, lehnt es gültige Nachrichten mit einer APERAK 313 ab oder nimmt ungültige an. Beides führt zu Fristverletzungen beim Absender bzw. zu falschen Daten bei uns.

## Entscheidungstreiber

- **Formatwechsel:** Eine neue AHB-Fassung muss ohne Codeänderung einspielbar sein, und eine Änderung soll als Diff sichtbar sein.
- **Mehrere Stände:** Zwei Stände müssen nebeneinander gelten können, für Nachrichten vor und nach einem Stichtag.
- **Fundstelle:** Jede Regel lässt sich auf Seite und Zeile im PDF zurückführen.
- **Keine Kopie:** BDEW-Texte werden nicht wörtlich veröffentlicht.
- **Keine erfundenen Fehler:** Eine Bedingung, die das System nicht entscheiden kann, darf nie zu einem Fehlercode führen.

## Entscheidung

### Ort

Die Prüfung lebt im App-Modul `pruefung`, Schicht `internal/domain`, ohne Spring und ohne JPA. Die EDIFACT-Bibliothek `mako-edifact` bleibt frei von BDEW-Fachregeln (ADR 0003). Sie liefert nur Syntax, Kennungen und die Zuordnung von Fehlergrund und Ebene auf DE0085.

### Ablage

`regeln/<gültig ab>/`, heute `regeln/2026-10-01/`. Der Verzeichnisname ist der Beginn der Gültigkeit.

| Datei | Inhalt |
|---|---|
| `formatversion.yaml` | Gültigkeitsbeginn, Dokumentstände mit SHA-256 der PDFs, vollständige UNH-Kennungen je Nachrichtentyp, Fristtoleranz bei der Formatumstellung |
| `pruefidentifikatoren.yaml` | alle PIDs je Typ mit Absender- und Empfängerrolle laut Anwendungsübersicht und dem Kennzeichen, ob eine Prüfschablone existiert |
| `<Typ>/struktur.yaml` | Segmentgruppenbaum und Segmente je MIG-Nr. mit Tag, Qualifier, Status, Wiederholbarkeit, Position und Format jedes Datenelements und dem Wertevorrat der M/R-Elemente |
| `<Typ>/bedingungen.yaml` | je Bedingung Wirkung, Verstoßart, Prüfbarkeit, eine Beschreibung in eigenen Worten, die Fundstelle und ein Prädikat |
| `<Typ>/pakete.yaml` | Pakete mit ihrer Paketvoraussetzung |
| `<Typ>/<PID>.yaml` | die Prüfschablone: jede Zeile des AHB mit Status, Operanden, Codes und Bedingungsausdruck |
| `gemeinsam/*.yaml` | Formatbedingungen, Zeitbausteine [UB1] bis [UB3], die Sommer- und Winterzeittabellen, Paare für negative Zeitintervalle |
| `fehler/*.yaml` | Verstoßart auf ERC der APERAK, Syntaxbefund auf Ebene der CONTRL |

### Geprüfte Prüfidentifikatoren

25 Schablonen. 18 davon erreichen uns als Lieferant. Die übrigen 7 senden wir selbst: Ihre Schablone dient der Prüfung eigener Nachrichten vor dem Versand. Kommen sie bei uns an, ergeben sie Z31.

| Typ | PID | Inhalt |
|---|---|---|
| UTILMD | 55001, 55002, 55003 | Anmeldung, Bestätigung und Ablehnung (verbrauchende MaLo) |
| UTILMD | 55004, 55005, 55006 | Abmeldung, Bestätigung, Ablehnung |
| UTILMD | 55007, 55008, 55009 | Abmeldung bzw. Beendigung der Zuordnung, Bestätigung, Ablehnung |
| UTILMD | 55010, 55011, 55012 | Anfrage zur Beendigung der Zuordnung, Bestätigung, Ablehnung |
| UTILMD | 55016, 55017, 55018 | Kündigung, Bestätigung, Ablehnung |
| UTILMD | 55036, 55037, 55038 | Existierende Zuordnung, Beendigung der Zuordnung, Aufhebung einer künftigen Zuordnung |
| UTILMD | 55077, 55078, 55080 | Anmeldung, Bestätigung und Ablehnung (erzeugende MaLo) |
| MSCONS | 13017, 13018, 13019, 13025 | Zählerstand, Lastgang Messlokation, Energiemenge, Lastgang Marktlokation |

`PruefidentifikatorListeTest` gleicht diese Liste mit den Daten ab.

- **55036 und 55038** sind aufgenommen, weil sie Antworten an den neuen Lieferanten sind. Ohne Schablone endete eine echte Netzbetreiberantwort als Klärfall.
- **PIDs ohne Schablone:** Ein PID, den wir als Lieferant empfangen, für den es aber keine Schablone gibt, wird nicht automatisch beantwortet und landet als Klärfall (ADR 0014).

### Ausdrücke und Normalform

Ein Bedingungsausdruck wird beim Laden einmal in Zweige der Form „Wächter ⇒ Anforderungen“ umgeformt (Allgemeine Festlegungen Kap. 6.4.6). Die Auswertung sieht danach nur noch Zweige.

- **Hinweise** [500] bis [899] werden vorher entfernt, weil sie nicht Teil einer Voraussetzung sind.
- **Voraussetzungen** werden Wächter. Format-, Wiederholungs- und Paketbedingungen werden Anforderungen.
- **Nebeneinander** ohne Operator bindet stärker als `∧ ∨ ⊻` und heißt „unter dieser Voraussetzung“. `F V` ergibt den Zweig `V ⇒ F`.
- **Alternativen:** `⊻` und `∨` mit Anforderungen wählen über ihre Wächter. Ein Verstoß entsteht nur, wenn keiner der Zweige mit wahrem Wächter erfüllt ist. Sind bei `⊻` mehrere Wächter wahr, zählt der erste erfüllte Zweig, ohne Fehler, weil das AHB APERAK die Entscheidung in diesem Fall dem Empfänger überlässt.
- **Sich ausschließende Formate:** `F1 ⊻ F2` ohne Wächter heißt „genau eines der Formate ist erfüllt“.
- **Pakete** `[kPn..m]` tragen ihre Paketvoraussetzung als Wächter.
- **Zeitbausteine:** [UB1] bis [UB3] werden durch ihren Ausdruck ersetzt.
- **Bedingte Anforderungen:** Eine Bedingung mit eigenem Wächter wird zu einer verschachtelten Auswahl, die ohne wahren Wächter nichts verlangt. Die übrigen Anforderungen der Zeile bleiben bestehen: In `[UB1] ∧ [495] ∧ ([130] ∨ [133])` wird [495] auch geprüft, wenn weder [130] noch [133] greift.
- **Was der Lader ablehnt:**
  - gemischte Operatoren ohne Klammern
  - Operanden, von denen einer einen Wächter hat und ein anderer nicht
  - `∨` zwischen Formaten ohne Wächter
  - Zeitbausteine, die sich selbst enthalten

### Wirkung

Vorgabe nach Nummernkreis: [1] bis [499] sind Voraussetzungen. [901] bis [999], [2000] bis [2499], Pakete und Zeitbausteine sind Anforderungen.

Abweichungen gibt es nur, wenn der Text einen Wert verlangt, statt eine Lage zu beschreiben. Sie stehen in den Daten:
- **UTILMD, Anforderung:** [38], [40], [41], [87], [88], [249], [292], [359], [360], [366], [368], [494]
- **MSCONS, Anforderung:** [117], [135], [494], [495]
- **MSCONS, bedingte Anforderung:** [130], [133]

### Auswertung

Die Logik ist dreiwertig: wahr, falsch, unbekannt (Kleene).

**Gruppeninstanzen** (AF Kap. 6.2.2 und 6.3):
- Eine Gruppenzeile wird in der Elterninstanz ausgewertet, ihre Kinder in jeder eröffneten Instanz.
- Eine nicht eröffnete Gruppe prüft ihre Kinder nicht.
- Eine vorhandene Gruppe, deren Status nicht zutrifft, wird samt Inhalt ignoriert, ohne Z39.

**Codes und Pakete:**
- Codes werden nur in Segmenten geprüft, die als Muss zum Tragen kommen.
- Pakete zählen über alle Vorkommen desselben Datenelements in den Wiederholungen des Segments (AF Kap. 6.9).

**Unbekannt** ist alles, was sich aus der Nachricht nicht entscheiden lässt:
- externe Daten
- fehlende Codelisten
- ein Zeitpunkt außerhalb der Sommer- und Winterzeittabellen

Eine unbekannte Bedingung erzeugt nie einen Fehler. Die Stelle steht mit Grund unter `nicht_geprueft` im Prüfergebnis. `docs/pruefung/abdeckung.md` zeigt je PID, wie viele Bedingungen und Zeilen maschinell prüfbar sind. `AbdeckungTest` hält die Datei aktuell.

**Sommer- und Winterzeit ([490], [491]):** Sie werden über die Tabellen der Allgemeinen Festlegungen (Kap. 3.5 und 3.6) entschieden, nicht über die Zonenregel von `Europe/Berlin`. Die Bedingungen verweisen ausdrücklich auf diese Tabellen. Die Tabellen reichen bis 31.10.2032 bzw. 27.03.2033, für die Vergangenheit ab 1996, weil die Quelle dafür keine Grenze nennt. Außerhalb ist das Ergebnis unbekannt, statt still weiterzurechnen. Ein Test gleicht die Tabellen sekundengenau mit der Zonenregel ab.

### Laden und Prüfung beim Start

`YamlRegelwerkLader` liest jedes Verzeichnis unter `regeln/` mit snakeyaml-engine.

- **Grenzen:** höchstens 2 MiB je Datei, keine Aliase, keine doppelten Schlüssel.
- **Fehler:** Jeder Fehler bricht den Start ab und nennt Datei und Pfad.
- **Abgleich beim Start:**
  - Jeder Code einer Schablone steht im Wertevorrat der Struktur.
  - Jede UNH-Kennung entspricht der Formatversion.
  - Qualifier und Segmentnummern stehen in der MIG.
  - Die Zeilenzahl jeder Schablone stimmt.
  - Jede Schablone gehört zu einem gelisteten PID.

### Formatversion und Regelstand

- **Wahl des Stands:** Der Stand wird über das Datum der Übertragungsdatei (UNB S004, in deutscher Zeit) und die vollständige Nachrichtenkennung (S009) gewählt. Das Datum ist nötig, weil sich ein AHB ändern kann, ohne dass sich die Kennung ändert.
- **Toleranz am Stichtag:** Eine Toleranz für die Wahl der Formatversion am Stichtag sehen die Quellen nicht vor. Die Toleranz rund um eine Formatumstellung gilt nur für die Antwortfristen (ADR 0014).
- **Regelstand:** Er ist Verzeichnis plus SHA-256 über alle Dateien. Jedes Prüfergebnis speichert ihn, so bleibt nachvollziehbar, welcher Stand eine Nachricht geprüft hat, auch nach einer stillen Korrektur.
- **Zwei Stände im Test:** Dass zwei Stände nebeneinander funktionieren, belegt ein Test mit einem erzeugten Stand `2099-04-01` und der erfundenen Kennung `S9.9`. Er ist als Testformatversion markiert und liegt nie unter `regeln/`. Produktiv gibt es heute einen Stand, den nächsten frühestens mit einer neuen BDEW-Fassung.

### Herkunft der Daten

- **Extraktion:** Die Dateien sind aus den BDEW-PDFs mit Gültigkeit ab 01.10.2026 extrahiert. Die PDFs stehen mit SHA-256 in `formatversion.yaml`.
- **Kontrolle:** Gegengelesen wurde
  - eine Stichprobe von 10 % der Zeilen
  - alle Prädikate
  - alle Ausnahmen bei der Wirkung
  - ein Vollabgleich der Codes
- **Urheberrecht:** Beschreibungen sind in eigenen Worten verfasst. Wörtliche Texte der BDEW stehen nicht im Repository, die Fundstelle `q` verweist auf Seite und Zeile.

## Verworfene Alternativen

- **Regeln im Java-Code:** Jede neue AHB-Fassung würde zum Release, und ein Diff der Regeln wäre ein Diff von Code.
- **JSON statt YAML:** Bei über 2 000 Zeilen von Hand gepflegter Daten ist YAML lesbarer und im Review leichter zu vergleichen. Die Risiken von YAML (Aliase, Typ-Tags, Größe) begrenzt der Lader.
- **Prüfung in der EDIFACT-Bibliothek:** Die Bibliothek bekäme BDEW-Fachregeln und eine YAML-Abhängigkeit, und die Abgrenzung aus ADR 0003 verwischte.
- **Nebeneinander als einfaches „und“:** Es verliert die Implikation „Format gilt nur unter dieser Voraussetzung“. Bei `F V` würde jede Nachricht ohne V einen Formatfehler bekommen.
- **Zweiwertige Logik:** Jede Bedingung ohne Daten müsste dann wahr oder falsch sein, und das System würde Fehler erfinden oder übersehen.

## Folgen

- **Gut:**
  - Eine neue AHB-Fassung ist ein neues Verzeichnis und ein Review.
  - Fehler in den Daten fallen beim Start auf, nicht im Betrieb.
  - Was nicht maschinell prüfbar ist, steht offen in `abdeckung.md`.
- **Schlecht:**
  - Die Extraktion aus den PDFs braucht Werkzeug und Gegenlesen, und Zeilenumbrüche in den PDFs haben beim ersten Lauf Codes verschluckt. Deshalb gibt es den Vollabgleich beim Start.
  - Die Sommer- und Winterzeittabellen müssen nachgepflegt werden, bevor sie 2032/2033 enden.
  - Ohne die Codelisten der Konfigurationen, OBIS und Ländercodes bleiben einige Bedingungen unbekannt.
