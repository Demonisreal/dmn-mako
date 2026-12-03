# 0015 Lieferende, Widerspruch und Lesarten

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

Übernimmt ein anderer Lieferant eine Marktlokation, die wir beliefern, fragt der Netzbetreiber uns mit einer 55010 nach der Beendigung. Wir sind dann alter Lieferant und müssen bis 09:00 am ersten Werktag nach dem Übertragungstag der Anmeldung antworten: mit Zustimmung (55011) oder Widerspruch (55012). Danach meldet der Netzbetreiber mit einer 55037, dass die Zuordnung endet, oder er schweigt, weil der Widerspruch gilt.

GPKE und AHB lassen dabei Lücken:

- Die 55037 trägt keine Referenz auf die 55010. Im AHB stehen in SG6 nur RFF+Z13 (`regeln/2026-10-01/UTILMD/55037.yaml`). Welcher Vorgang gemeint ist, muss das System selbst herausfinden.
- Ein Netzbetreiber kann einen Widerspruch übergehen und trotzdem beenden.
- Dateien einer Abholung werden nebeneinander verarbeitet. APERAK und 55037 können in jeder Reihenfolge ankommen.
- Für einige Angaben nennen die Quellen keinen Wert.

## Entscheidungstreiber

- Wir antworten immer rechtzeitig, auch ohne Sachbearbeitung, sonst gilt die Zustimmung als erteilt.
- Eine verirrte oder veraltete 55037 darf keine Belieferung beenden, die nichts mit ihr zu tun hat.
- Das Ergebnis eines Vorgangs hängt nicht von der Reihenfolge ab, in der seine Eingänge verarbeitet werden.
- Wo eine Quelle schweigt, steht die gewählte Lesart hier und im Test, nicht nur im Code.

## Entscheidung

### Wer eine 55010 schicken darf

Eine 55010 nimmt das System nur vom Netzbetreiber der Marktlokation an. Die Entscheidung fällt an einer Stelle, in der Zuordnungsauskunft der Prüfung (`JdbcZuordnungsauskunft`):

- Beliefern wir die Marktlokation am Stichtag nicht, lehnt die APERAK mit Z18 ab.
- Beliefern wir sie, ist der Absender aber nicht der Netzbetreiber, den wir zur Marktlokation führen, lehnt die APERAK mit Z17 ab („Absender ist zum angegebenen Zeitintervall / Zeitpunkt dem Objekt nicht zugeordnet“, APERAK-AHB 1.1, Kapitel Fehlercodes, S. 35 f.). Der Code stammt aus dem APERAK-AHB, nicht aus dem EBD: Die EBD und Codelisten 4.3 nennen Z17 und Z18 nicht. Die Nutzungseinschränkungen dort nennen UTILMD mit BGM+E01, E03, E35 und Z88, die 55010 hat BGM+E02. Zusätzlich entsteht ein Klärfall ABSENDER_NICHT_NETZBETREIBER mit hoher Priorität. Ein Lieferende-Vorgang entsteht nicht.
- Als zweite Sperre prüft auch die Verarbeitung (`NachrichtVerarbeiten.beendigungsanfrage`), dass der UNB-Absender der Netzbetreiber der Marktlokation ist, und bricht sonst ab. Das greift nur, wenn die Prüfung umgangen wurde, etwa über eine doppelte Vorgangsnummer (siehe [ADR 0014](0014-antworten-auf-eingehende-dateien.md)).

Als Absender gilt in Prüfung und Verarbeitung der UNB-Absender (DE0004), nicht NAD+MS. Nur er ist über die Absenderbindung an den Kanal gebunden, NAD+MS gibt der Partner selbst an. Die Allgemeinen Festlegungen 6.1d (Kap. 2.13, S. 17) verlangen ohnehin, dass beide dieselbe MP-ID tragen. Die Gegenpartei eines Lieferendes ist damit der UNB-Absender der 55010, und die 55037 wird gegen ihren UNB-Absender zugeordnet.

### Antwort auf die 55010

Die Antwort entsteht automatisch beim Eingang der Anfrage (`Beendigungsentscheidung`):

| Lage | Antwort |
| --- | --- |
| Anfrage nach 07:00 am ersten Werktag nach dem Übertragungstag eingegangen | Widerspruch A43 |
| Vertragsbindung reicht bis zum angefragten Ende oder darüber | Widerspruch A35 |
| sonst | Zustimmung A36 zum angefragten Ende |

Die Antwortfrist ist 09:00 am ersten Werktag nach dem Übertragungstag, eine Erinnerung kommt um 08:00. „Bis 09:00“ heißt bis einschließlich 09:00:00, „nach 07:00“ heißt ab 07:00:01.

### Fiktion um 09:00

Geht unsere Antwort erst nach 09:00 hinaus, gilt die Zustimmung als erteilt (GPKE Teil 2 S. 22). Der Vorgang geht nach ZUSTIMMUNG_FINGIERT, und es entsteht ein Klärfall. Auf die APERAK zu dieser Antwort wartet das System nicht, die Antwort ist fachlich unerheblich.

### Widerspruch und BELIEFERUNG_BLEIBT

- Nach einem Widerspruch steht der Vorgang auf WIDERSPROCHEN. Die APERAK des Netzbetreibers ändert daran nichts.
- Läuft die Beendigungsfrist ab (12:00 am ersten Werktag nach dem Übertragungstag) und ist keine 55037 gekommen, schließt der Vorgang als BELIEFERUNG_BLEIBT.
- Kommt danach doch eine 55037, die zu diesem Vorgang passt, öffnet er sich wieder. Er geht nach ENDE_ANGEKUENDIGT, die Belieferung endet, und es entsteht ein Klärfall WIDERSPRUCH_UEBERGANGEN mit hoher Priorität. Veröffentlicht wird `VorgangWiedereroeffnet`, kein zweites `VorgangAbgeschlossen`. Für Kafka-Abnehmer gilt das spätere `VorgangAbgeschlossen` desselben Vorgangs.

### Zuordnung der 55037

Zugeordnet wird fachlich, in einer Abfrage (`Lieferendesuche`), die Zuordnungsauskunft und Eingangsverarbeitung gemeinsam nutzen:

- Kandidat ist ein Lieferende derselben MaLo, dessen Gegenpartei der Absender der 55037 ist.
- Ein offenes Lieferende passt unabhängig vom Datum. Ein abweichendes DTM+93 erreicht den Vorgang und wird dort ZUORDNUNGSENDE_UNZULAESSIG mit Klärfall. Das sagt der Sachbearbeitung mehr als eine Ablehnung mit Z33.
- Ein Lieferende in BELIEFERUNG_BLEIBT passt nur, wenn DTM+93 genau dem angefragten Ende entspricht. Ein Widerspruch von vor einem Jahr bleibt das jüngste Lieferende der MaLo, solange keine neue 55010 kam. Ohne diese Bedingung würde eine verirrte 55037 ihn wiedereröffnen.
- Offene gehen vor BELIEFERUNG_BLEIBT, bei mehreren Treffern gewinnt der jüngste.
- Alles andere, auch ein abgeschlossenes Lieferende, ergibt in der Zuordnungsauskunft Z33. Ist die MaLo unbekannt, ist es Z10.

### Reihenfolge von APERAK und 55037

Kommen APERAK und 55037 zu einem widersprochenen Lieferende in derselben Abholung, ist ihre Reihenfolge offen. In beiden Reihenfolgen endet der Vorgang in ENDE_ANGEKUENDIGT mit genau einem Klärfall WIDERSPRUCH_UEBERGANGEN. `VorgangWiedereroeffnet` kommt nur, wenn die Beendigungsfrist den Vorgang schon als BELIEFERUNG_BLEIBT geschlossen hatte. Ein Unit-Test prüft den Weg „55037 zuerst, APERAK danach“.

### Lesarten

- **Ende ungleich angefragtem Beginn:** Jedes DTM+93 in der 55037, das vom angefragten Zuordnungsbeginn des neuen Lieferanten abweicht, ist ZUORDNUNGSENDE_UNZULAESSIG, nicht nur ein späteres. Wir stimmen nur diesem einen Datum zu. Bei einem früheren Ende wären die Tage dazwischen ohne Lieferant.
- **Gleiche 55037 noch einmal:** In ENDE_ANGEKUENDIGT und ABGESCHLOSSEN ist dieselbe 55037 ohne Wirkung, ein anderes Ende ist ein verbotener Übergang.
- **Schlusswert:** Tag 0 ist der Tag des Zuordnungsendes. Fällig ist der Schlusswert um 00:00 des Folgetags von Tag 5 (intelligentes Messsystem) bzw. Tag 28 (konventionelle und moderne Messeinrichtung), jeweils in deutscher Zeit. Ist die Messtechnik unbekannt, gelten 28 Tage, die längste zulässige Frist. Mit 5 Tagen gäbe es Fehlalarme bei konventionellen Zählern.
- **Kalenderjahr fehlt:** Lässt sich eine Stichzeit nicht berechnen, weil der Werktagskalender das Jahr nicht kennt, gilt die Anfrage als rechtzeitig und unsere Antwort als fristgerecht. Das System antwortet sofort und meldet einen Klärfall KALENDERJAHR_FEHLT mit hoher Priorität (siehe [ADR 0013](0013-werktagskalender-als-daten.md)).
- **Einzug:** Die Vertriebs-API kennt `WECHSEL` (STS+7 E03) und `EINZUG` (E01, Einzug in eine bestehende Marktlokation), beide mit der Ergänzung ZW4. Das MIG kennt auch E02 „Einzug in Neuanlage“, der AHB lässt bei 55001 aber nur E01 und E03 zu. Wie ein Einzug in eine Neuanlage anzumelden ist, sagen beide Dokumente nicht. Die API bietet ihn deshalb nicht an.
- **DTM+Z08 bei A06:** Lehnt der Netzbetreiber eine Anmeldung mit A06 ab, weil schon eine andere läuft, gibt der Simulator als „Datum für nächste Bearbeitung“ 11:00 am ersten Werktag nach dem Übertragungstag der laufenden Anmeldung an, als Zeitpunkt in UTC. Das deckt sich mit EBD E_0622 S. 75 und GPKE Teil 2 S. 19 und 22, steht dort aber nicht ausdrücklich. Fehlt das Kalenderjahr, setzt der Simulator 11:00 am Kalendertag nach der Verarbeitung, in deutscher Zeit, und schreibt eine Warnung ins Log. Ein leeres Pflichtfeld entsteht so nicht.

## Verworfene Alternativen

- **Freigabe der Antwort durch die Sachbearbeitung:** Ohne Cockpit würde die Frist um 09:00 regelmäßig reißen, und die Zustimmung gälte als erteilt. Eine Prüfliste vor der Antwort kann mit dem Cockpit kommen.
- **55037 über das letzte Lieferende der MaLo zuordnen:** Ein jahrealter Widerspruch würde wiedereröffnet.
- **55037 nur offenen Lieferenden zuordnen:** Ein übergangener Widerspruch käme nie an. Die Belieferung endete beim Netzbetreiber, bei uns liefe sie weiter.
- **Datum für alle Lieferenden im Schlüssel:** Eine 55037 mit falschem Datum zu einem offenen Vorgang bekäme Z33. Der Klärfall ZUORDNUNGSENDE_UNZULAESSIG, der der Sachbearbeitung den Fehler zeigt, entstünde nie.

## Folgen

- **Gut:**
  - Wir antworten immer innerhalb der Frist, ohne dass jemand eingreifen muss.
  - Jede Abweichung des Netzbetreibers vom erwarteten Ablauf wird ein Klärfall mit Grund, nicht ein still hängender Vorgang.
  - Die Zuordnung der 55037 steht an einer Stelle, Auskunft und Verarbeitung können nicht auseinanderlaufen.
- **Schlecht:**
  - Die fachliche Zuordnung ohne Referenz bleibt eine Lesart. Schickt ein Netzbetreiber zwei Beendigungen zur selben MaLo mit verschiedenen Daten, gewinnt das offene, jüngste Lieferende.
  - Den Schlusswert erkennt der Vorgang erst, wenn der Messwertimport ihn meldet. Bis dahin bleibt er in ENDE_ANGEKUENDIGT mit offener Frist SCHLUSSWERT.
  - Den Netzbetreiber der Marktlokation kennt das System aus der eigenen Anmeldung oder aus dem Bestand. Nach einem Netzbetreiberwechsel im Netzgebiet steht dort der alte Netzbetreiber, bis jemand ihn ändert. Eine 55010 des neuen Netzbetreibers wird bis dahin mit Z17 abgelehnt. Der Klärfall ABSENDER_NICHT_NETZBETREIBER macht das sichtbar, die Frist um 09:00 kann aber reißen.
