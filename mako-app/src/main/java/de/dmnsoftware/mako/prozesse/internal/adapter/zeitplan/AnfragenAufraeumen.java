package de.dmnsoftware.mako.prozesse.internal.adapter.zeitplan;

import de.dmnsoftware.mako.prozesse.internal.application.Lieferanmeldungen;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class AnfragenAufraeumen {

  private final Lieferanmeldungen lieferanmeldungen;

  AnfragenAufraeumen(Lieferanmeldungen lieferanmeldungen) {
    this.lieferanmeldungen = lieferanmeldungen;
  }

  @Scheduled(cron = "0 15 3 * * *", zone = "Europe/Berlin")
  void aufraeumen() {
    lieferanmeldungen.aufraeumen();
  }
}
