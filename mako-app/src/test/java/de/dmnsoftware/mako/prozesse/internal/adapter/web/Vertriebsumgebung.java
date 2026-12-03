package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

final class Vertriebsumgebung {

  static final String MANDANT = "9900000000011";
  static final String NETZ = "9900000000029";

  private Vertriebsumgebung() {}

  static final class StellbareUhr extends Clock {

    private final AtomicReference<Instant> jetzt;

    StellbareUhr(Instant jetzt) {
      this.jetzt = new AtomicReference<>(jetzt);
    }

    void stellen(Instant zeitpunkt) {
      jetzt.set(zeitpunkt);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(jetzt.get(), zone);
    }

    @Override
    public Instant instant() {
      return jetzt.get();
    }
  }

  static String anmeldung(String malo, LocalDate beginn, String kundennummer) {
    return """
    {
      "malo": "%s",
      "netzbetreiber": "%s",
      "zuordnungsbeginn": "%s",
      "grund": "WECHSEL",
      "kundenart": "HAUSHALT",
      "kundennummer": "%s",
      "kunde": {"nachname": "Beispiel", "vorname": "Erika"},
      "korrespondenzanschrift": {
        "strasse": "Musterweg",
        "hausnummer": "12",
        "postleitzahl": "01234",
        "ort": "Musterstadt",
        "land": "DE"
      },
      "bilanzkreis": "11YMUSTER-BK-0001"
    }
    """
        .formatted(malo, NETZ, beginn, kundennummer);
  }
}
