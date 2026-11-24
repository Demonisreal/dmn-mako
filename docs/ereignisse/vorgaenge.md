# Vorgangsereignisse auf Kafka

Topic `mako.vorgaenge.v1`. Die Anwendung veröffentlicht dort, wann ein Lieferantenwechsel beginnt und wie er endet. Andere Ereignisse verlassen die Anwendung nicht.

- **Schlüssel:** die Vorgangs-ID als Text. Alle Ereignisse eines Vorgangs landen in derselben Partition.
- **Wert:** JSON in UTF-8, ein Objekt je Nachricht. Zeitpunkte stehen in UTC nach ISO 8601, Tage als `JJJJ-MM-TT`.
- **Zustellung:** mindestens einmal. Ein Ereignis kann doppelt ankommen, etwa nach einem Kafka-Ausfall. Abnehmer erkennen Wiederholungen an `ereignis`.
- **Ausfall:** Der Producer schreibt mit `acks=all` und `enable.idempotence=true`, beides Standard in kafka-clients 4.4. Er wartet höchstens 10 s auf Metadaten (`max.block.ms`) und gibt einen Versand nach 30 s auf (`delivery.timeout.ms`, `request.timeout.ms` 10 s). Danach bleibt das Ereignis in der Event Publication Registry offen. Die Neuzustellung reicht es frühestens 2 Minuten nach der Veröffentlichung erneut ein, danach mit wachsendem Abstand (1, 2, 4, 8 … Minuten seit dem letzten Versuch, höchstens 30 Minuten). Aufgegeben wird ein Ereignis für Kafka erst, wenn es einen Tag alt ist (`mako.ereignisse.externalisierung-aufgeben-nach`), nicht nach einer Zahl von Versuchen. Ein Kafka-Ausfall zeigt sich an `mako_ereignisse_offen` (offene Ereignisse älter als 5 Minuten). Steigt der Wert, ist der Broker oder ein interner Listener gestört.
- **Inhalt:** nur Kennungen und Codes. Namen, Anschriften und Kundennummern stehen nicht im Ereignis.
- **Änderungen:** Neue Felder können dazukommen, Abnehmer ignorieren unbekannte Felder. Wer ein Feld entfernt oder umbenennt, legt ein neues Topic mit höherer Versionsnummer an.

Die Beispiele unten sind die eingecheckten Vertragsdateien unter `mako-app/src/test/resources/prozesse/ereignisse/`. `VorgangsereignisseVertragTest` vergleicht die Serialisierung damit, `VorgangsereignisseKafkaIT` die Nachrichten auf dem Topic.

## `VorgangGestartet`

Ein Vorgang wurde angelegt: unsere Anmeldung (`LIEFERBEGINN`) oder eine Beendigungsanfrage des Netzbetreibers, weil ein anderer Lieferant die Marktlokation übernimmt (`LIEFERENDE`).

| Feld | Typ | Bedeutung |
|---|---|---|
| `ereignis` | UUID | Kennung dieses Ereignisses |
| `mandant` | Text, 13 Ziffern | MP-ID des Lieferanten, für den der Vorgang läuft |
| `vorgang` | UUID | Vorgangs-ID, zugleich der Schlüssel |
| `art` | `LIEFERBEGINN`, `LIEFERENDE` | Richtung des Wechsels |
| `malo` | Text, 11 Ziffern | Marktlokations-ID |
| `zuordnungsbeginn` | Tag | angefragter Beginn der Zuordnung |
| `zeitpunkt` | Zeitpunkt | Anlage des Vorgangs |

```json
{
  "ereignis": "7d3f2a1e-4c5b-4e8a-9f10-2b6c8d4e1a01",
  "mandant": "9900000000011",
  "vorgang": "0b8e5c2d-6a41-4f3e-8d27-91c4e7a5b302",
  "art": "LIEFERBEGINN",
  "malo": "51238696781",
  "zuordnungsbeginn": "2026-12-01",
  "zeitpunkt": "2026-11-24T08:15:00Z"
}
```

## `VorgangAbgeschlossen`

Ein Vorgang hat einen Endzustand erreicht.

| Feld | Typ | Bedeutung |
|---|---|---|
| `ereignis`, `mandant`, `vorgang`, `art`, `malo` | | wie bei `VorgangGestartet` |
| `ergebnis` | `ZUGEORDNET`, `ABGELEHNT`, `ABGEWIESEN`, `BELIEFERUNG_BLEIBT`, `ABGESCHLOSSEN` | Endzustand. Die ersten drei gehören zum Lieferbeginn, die letzten zwei zum Lieferende. |
| `grundcode` | Text oder `null` | Antwortcode der Gegenseite, etwa `A07` aus einer 55003, `Z14` aus einer APERAK oder `CONTRL` |
| `zeitpunkt` | Zeitpunkt | Erreichen des Endzustands |

```json
{
  "ereignis": "c2a9e4f7-1b3d-4a6e-8c05-7f2d9b1e6a03",
  "mandant": "9900000000011",
  "vorgang": "0b8e5c2d-6a41-4f3e-8d27-91c4e7a5b302",
  "art": "LIEFERBEGINN",
  "malo": "51238696781",
  "ergebnis": "ABGELEHNT",
  "grundcode": "A07",
  "zeitpunkt": "2026-11-25T10:02:00Z"
}
```

Ein Lieferende in `BELIEFERUNG_BLEIBT` kann noch einmal aufgehen, wenn der Netzbetreiber den Widerspruch übergeht. Dafür gibt es kein eigenes Kafka-Ereignis. Für Abnehmer gilt dann das spätere `VorgangAbgeschlossen` desselben Vorgangs.
