package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.kalender.KalenderjahrFehlt;
import de.dmnsoftware.kalender.Werktagskalender;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

final class Stichzeiten {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final Werktagskalender kalender;

  Stichzeiten(Werktagskalender kalender) {
    this.kalender = kalender;
  }

  LocalDate uebertragungstag(Instant uebertragungszeitpunkt) {
    return kalender.kalendertag(uebertragungszeitpunkt);
  }

  Optional<LocalDate> spaetesterUebertragungstag(LocalDate zuordnungsbeginn) {
    try {
      return Optional.of(kalender.letzterWerktagVor(zuordnungsbeginn).minusDays(1));
    } catch (KalenderjahrFehlt e) {
      return Optional.empty();
    }
  }

  Optional<Instant> antwortAltlieferant(LocalDate uebertragungstag) {
    return amErstenWerktag(uebertragungstag, LocalTime.of(9, 0));
  }

  Optional<Instant> antwortNetzbetreiber(LocalDate uebertragungstag) {
    return amErstenWerktag(uebertragungstag, LocalTime.of(11, 0));
  }

  private Optional<Instant> amErstenWerktag(LocalDate uebertragungstag, LocalTime uhrzeit) {
    try {
      return Optional.of(
          kalender
              .naechsterWerktag(uebertragungstag)
              .atTime(uhrzeit)
              .atZone(DEUTSCHE_ZEIT)
              .toInstant());
    } catch (KalenderjahrFehlt e) {
      return Optional.empty();
    }
  }
}
