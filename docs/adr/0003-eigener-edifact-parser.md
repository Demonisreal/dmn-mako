# 0003 Eigener EDIFACT-Parser

- Status: angenommen
- Datum: 2026-11-23

## Kontext und Problem

dmn-mako muss UTILMD Strom, MSCONS, APERAK und CONTRL lesen und schreiben, in den Formatversionen, die seit 01.10.2026 gelten (BNetzA-Mitteilung Nr. 56). Dateien kommen von fremden Marktpartnern und gelten als feindlich. Für die CONTRL braucht jeder Syntaxfehler eine genaue Fundstelle: Segmentposition, Datenelement und Komponente. Ein Interchange mit Hunderttausenden Lastgangwerten muss sich lesen lassen, ohne dass die ganze Datei im Speicher landet.

## Entscheidungstreiber

- Fehlerangaben, aus denen sich eine CONTRL direkt bauen lässt (DE0085, DE0096, S011)
- byte-genaues Wiederschreiben, damit Rohdaten und erzeugte Nachrichten nachvollziehbar bleiben
- feste Grenzen gegen feindliche Dateien
- Streaming bei konstantem Speicher
- keine Abhängigkeit vom Anwendungsframework, die Bibliothek muss ohne Spring testbar sein

## Entscheidung

Eine eigene Bibliothek `mako-edifact` im Paket `de.dmnsoftware.edifact`. Es liegt bewusst außerhalb von `de.dmnsoftware.mako`, sonst würde Spring Modulith die Klassen dem App-Modul `edifact` zuschlagen. Die Bibliothek hat vier Schichten, die nur in einer Richtung voneinander abhängen. Eine ArchUnit-Regel prüft das.

| Schicht | Inhalt | nutzt |
| --- | --- | --- |
| `nachricht` | typisierte Sichten `Utilmd`, `Mscons`, `Aperak`, `Contrl` mit je einem Leser und Schreiber | `interchange`, `syntax`, `kennung` |
| `interchange` | `InterchangeLeser` als flacher Iterator über Ereignisse (`NachrichtBeginn`, `Nutzsegment`, `NachrichtEnde`, `InterchangeEnde`), `Nachrichtensammler`, `InterchangeSchreiber` | `syntax`, `kennung` |
| `syntax` | `SegmentLeser` und `SegmentSchreiber`, `Trennzeichen`, `LeseGrenzen`, `EdifactSyntaxFehler` | |
| `kennung` | `MaloId`, `MeloId`, `MarktpartnerId`, `Pruefidentifikator`, `Pruefziffernverfahren` | |

### Syntax

| Thema | Festlegung | Grundlage |
| --- | --- | --- |
| Zeichensatz | Der Leser nimmt einen `InputStream` und dekodiert ISO-8859-1 selbst, ein Byte ist ein Zeichen. Der Schreiber prüft jedes Zeichen und meldet Zeichen über 0xFF mit genauer Position als Fehler, statt sie still zu ersetzen. UNB S001 muss `UNOC:3` sein. | Allgemeine Festlegungen 6.1d, S. 50 |
| Steuerzeichen | 0x00 bis 0x1F und 0x7F bis 0x9F sind ungültig, beim Lesen wie beim Schreiben. | UNOC |
| Zeilenumbrüche | Der Leser überspringt CR und LF direkt nach einem Segmentende, der Schreiber erzeugt keine. | Die Allgemeinen Festlegungen regeln Umbrüche nicht. In der Praxis kommen Dateien mit einem Segment je Zeile vor, sie müssen lesbar sein. |
| UNA | optional. Die sechs Zeichen sind verschieden, Leerzeichen nur auf dem reservierten Platz, Dezimalzeichen `.` oder `,`. | AF S. 49 |
| Freigabezeichen | nur vor einem Trennzeichen, dem Segmentende oder sich selbst. Sonst ist es ein Fehler. | AF S. 49, MIG UTILMD S2.2 S. 73 |
| Hülle | UNB bis UNZ, darin UNH bis UNT. Funktionsgruppen (UNG) und Daten außerhalb der Hülle sind Fehler. UNT zählt UNH und UNT mit, alle Referenzen müssen übereinstimmen. | AF S. 14 ff., CONTRL-MIG 2.0b S. 15 |
| Zahlen | Vor `BigDecimal` geprüft gegen `-?[0-9]+(D[0-9]+)?`, D ist das Dezimalzeichen aus UNA, höchstens 35 Zeichen. Exponenten gibt es nicht. | AF S. 22 f. |
| Zeit | DTM 303 wird mit Offset gelesen und als `Instant` geführt, geschrieben wird immer UTC (`?+00`). Deutsche Zeit gibt es nur in der Fachlogik. | MIG UTILMD S. 29, AF Kap. 3.2 |

Auf Segmentebene wird die kanonische Form byte-genau wiedergeschrieben, also ohne Zeilenumbrüche. Leere Elemente und Komponenten am Ende und in der Mitte bleiben erhalten. UNB und UNZ entstehen beim Schreiben aus denselben Feldern des `Interchangekopf`, damit Referenz und Partner nie auseinanderlaufen. Auf Interchange-Ebene ist der Rundweg deshalb byte-genau, solange das UNB in kanonischer Form vorlag. Typisierte Schreiber lassen leere Enden weg, wie ISO 9735 es vorsieht.

Der Schreiber prüft eine Nachricht vollständig, bevor er das erste Byte schreibt. Eine halbe Nachricht mit UNH, aber ohne UNT kann so nicht entstehen. Die Segmentlänge gilt beim Schreiben genauso wie beim Lesen.

Ob ein falscher UNZ vorliegt, steht erst am Ende der Datei fest. Wer streamt, behandelt den Interchange deshalb als Ganzes und übernimmt nichts, bevor `InterchangeEnde` gelesen ist.

### Fehler

`EdifactSyntaxFehler` nennt den Grund, die Segmentnummer, den Byte-Offset und, wenn der Fehler in einer Nachricht liegt, Nachrichtenreferenz, Segmentposition (UNH = 1), Datenelement und Komponente. Jeder Grund ist je Ebene einem Code aus DE0085 der CONTRL zugeordnet. `ZAEHLER_FALSCH` ist überall 29, `FREIGABE_UNGUELTIG` ist auf UCI 21 und darunter 22. Ein fehlendes UNT (`UNT_FEHLT`) wird immer im UCM gemeldet, gleich ob es am Dateiende, am UNZ oder an einem neuen UNH auffällt. Wo die CONTRL keinen eigenen Code kennt, etwa bei überschrittenen Grenzen, steht der nächstpassende. Für die CONTRL trägt ein Fehler im UNB das rohe UNB-Segment und ein Fehler in einer Nachricht deren Nachrichtenkennung (S009). UCI, UCM, UCS und UCD erlauben laut CONTRL-MIG verschiedene Codes, ein Test prüft jede Zuordnung von Grund und Ebene dagegen. Absender und Empfänger im UCI sowie die Nachrichtenkennung im UCM werden roh übernommen, damit sich auch eine fehlerhafte Angabe zurückmelden lässt.

Die Meldung eines Fehlers (`getMessage()`) enthält keine Nutzdaten aus der Datei. Sie nennt nur Grund, Segmentnummer, Byte-Offset, Datenelement und Komponente, dazu die Segmentkennung und den Qualifier, aber nur wenn beide wie ein Code aussehen (etwa `LOC+Z16`). So landen weder Kennungen noch Namen und Adressen im Log, und eine präparierte Datei kann das Log nicht verfälschen. Für die gezielte Fehlersuche gibt es `detail()` (höchstens 120 Zeichen) und `auszug()` (höchstens 40 Zeichen an der Fehlerstelle). Beide maskieren Steuerzeichen und Zeichen außerhalb von ISO-8859-1. Auch die Wertobjekte für Kennungen nennen in ihren Ausnahmen keine Werte.

Nach einem Fehler sind Leser, Sammler und Schreiber verbraucht. Jeder weitere Aufruf wirft `IllegalStateException`, damit niemand mitten in einem kaputten Segment weiterliest und Folgefehler an falscher Stelle meldet.

Lese- und Abbruchfehler (`EdifactLesefehler`) sind eine eigene Art, weil sie keine CONTRL auslösen. Der Leser prüft regelmäßig, ob der Thread unterbrochen wurde, auch mitten in langen Segmenten und in Folgen von Zeilenumbrüchen. Ein Zeitlimit setzt der Aufrufer.

### Grenzen gegen feindliche Dateien

| Grenze | Standard | Begründung |
| --- | --- | --- |
| Segmentlänge | 8 192 Bytes | Das längste Segment in den genutzten Nachrichten, FTX mit 5 × an..512, bleibt auch mit Freigabezeichen darunter. |
| Elemente je Segment, Komponenten je Element | je 99 | UNB hat 11 Elemente, Nutzsegmente weniger. |
| Gesamtgröße | 256 MiB | gewählt. Eine verbindliche Obergrenze der BNetzA ist nicht belegt. |
| Segmente je Nachricht, Nachrichten je Interchange | je 999 999 | UNT 0074 und UNZ 0036 sind n..6. Der Schreiber hält sich an dieselben Grenzen. |
| Bytes je gesammelter Nachricht | 4 MiB | gilt nur für den `Nachrichtensammler`, der eine Nachricht für die typisierten Sichten vollständig aufbaut. Gemessen braucht eine gesammelte Nachricht je nach Aufbau das 26- bis 44-fache ihrer Größe im Heap, im ungünstigsten Fall also rund 180 MB. Wer die Grenze erhöht, braucht entsprechend mehr Heap und eine Grenze für gleichzeitige Uploads. |

### Typisierte Sichten

Die Modelle bilden nur ab, was Lieferantenwechsel, Abmeldung und Messwertempfang brauchen. Die Rohsegmente bleiben daneben erhalten.

- **UTILMD (MIG S2.2):**
  - BGM, DTM+137, NAD+MS/MR
  - je Vorgang IDE+24, DTM+92/93, STS+7 und STS+E01
  - LOC+Z16 (Marktlokation), LOC+Z17 (Messlokation)
  - RFF+Z13 (Prüfidentifikator), RFF+TN
- **MSCONS (MIG 2.5):**
  - BGM, DTM+137, RFF+Z13, NAD+MS/MR, UNS
  - je Messreihe NAD+DP und LOC+172. Der Meldepunkt ist eine Marktlokation oder eine Messlokation, im Modell als `sealed interface Meldepunkt`.
  - je Position LIN, PIA+5 (OBIS) und QTY mit Status, Menge und Einheit, dazu entweder eine Messperiode (DTM+163/164) oder ein Nutzungszeitpunkt (DTM+7)
- **APERAK (MIG 2.2):**
  - BGM 312/313, DTM+137
  - Bezüge RFF+ACE/AGO/TN mit DTM+171
  - NAD+MS/MR, ERC (Fehlercode)
  - RFF+ACW/AGO/TN der fehlerhaften Nachricht
- **CONTRL (MIG 2.0b):** vollständig abgebildet, also UCI, UCM, UCS und UCD. CONTRL hat kein BGM, DTM oder NAD.

Wer nicht abgebildete Segmente in UTILMD, MSCONS und APERAK findet, überspringt sie. Bei CONTRL ist jedes fremde Segment ein Fehler.

### Kennungen

| Kennung | Regel | Grundlage |
| --- | --- | --- |
| Marktlokations-ID | 11 Ziffern, erste Stelle 1 bis 9, Prüfziffer nach dem Lok-und-Waggon-Verfahren | BDEW-Anwendungshilfe Identifikatoren V1.2, S. 6, 15 |
| Marktpartner-ID | 13 Ziffern. Mit `99` (BDEW, dritte Stelle 0 bis 8) und `98` (DVGW) gilt Lok und Waggon, bei einer GLN die GS1-Prüfziffer. Welches Verfahren gilt, ergibt sich aus der Vergabestelle im UNB (0007) bzw. NAD (3055). | ebd. S. 5 |
| Messlokations-ID | `DE` und 31 Zeichen aus Ziffern und Großbuchstaben, ohne Prüfziffer | MIG UTILMD S2.2, S. 81 |
| Prüfidentifikator | fünf Ziffern | MIG UTILMD S. 83, MIG MSCONS S. 14 |

Das Lok-und-Waggon-Verfahren erkennt nicht jeden Tippfehler. Eine Änderung um 5 auf einer geraden Stelle bleibt unbemerkt, weil sich die gewichtete Summe dann um 10 ändert und ihr Rest modulo 10 gleich bleibt. Die Tests halten das ausdrücklich fest (`46373559241` ist ebenso gültig wie das offizielle Beispiel `41373559241`). Das Verfahren wird nicht durch ein „besseres“ ersetzt, denn es ist so vorgegeben.

## Verworfene Alternativen

- **StAEDI** (Apache-2.0): ein ausgereifter, streamender EDIFACT-Leser mit Validierung gegen Schemas. Er kennt keine EDI@Energy-Schemas, die müssten aus den MIGs erst gebaut werden. Seine Fehlermeldungen müssten auf die CONTRL-Codes umgesetzt werden, und das Verhalten bei abweichendem UNA und bei der Zeichensatzprüfung wäre eine fremde Annahme. Wer eine bestehende EDIFACT-Strecke erweitert, die schon auf StAEDI aufsetzt, sollte dabei bleiben.
- **EDIReader** (GPL-3.0): Die Lizenz passt nicht zu einem Produkt, das Kunden einsetzen.
- **Werkzeuge von Hochfrequenz** (Python, C#): Maschinenlesbare AHBs reichen nur bis zur Formatversion vom Oktober 2025 und werden nicht mehr gepflegt. Eine Java-Bibliothek gibt es dort nicht.
- **Kommerzielle Konverter:** In der Praxis verbreitet. Für einen Lieferanten mit vier Nachrichtentypen stehen Lizenzkosten und Integrationsaufwand in keinem Verhältnis zum Nutzen.

## Folgen

- Gut: Fehler tragen alles, was eine CONTRL braucht. Grenzen und Zeichensatz liegen in der eigenen Hand und sind getestet, auch mit zufällig verstümmelten Dateien.
- Gut: Der Ereignisstrom braucht konstanten Speicher. Ein Test liest mit 32 MiB Heap ein Interchange mit zehn Nachrichten und zusammen über einer Million Segmenten.
- Schlecht: Die typisierten Sichten sammeln eine Nachricht vollständig. Das ist vertretbar, weil die Sammelgrenze sie deckelt. Ein Test zeigt mit 32 MiB Heap, dass der Sammler mit `NACHRICHT_ZU_GROSS` abbricht statt mit `OutOfMemoryError`. Sehr große Lastgänge liest man über den Ereignisstrom, für den die Grenze nicht gilt. Ein Test liest eine MSCONS mit über 18 MB im Strom vollständig.
- Schlecht: Der Parser ist eigener Code, der gepflegt werden muss. Neue Formatversionen ändern vor allem die typisierten Sichten.
- Offen: Die CONTRL-MIG 2.0b lag nur als Konsultationsfassung vor. Die Abbildung ist gegen die finale Fassung zu prüfen, sobald sie vorliegt.
