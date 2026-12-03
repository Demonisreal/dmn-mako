package de.dmnsoftware.mako.klaerfall.internal.domain;

import de.dmnsoftware.kalender.KalenderjahrFehlt;
import de.dmnsoftware.kalender.Werktagskalender;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

public final class Klaerfrist {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  private final Werktagskalender kalender;

  public Klaerfrist(Werktagskalender kalender) {
    this.kalender = kalender;
  }

  public Instant einWerktag(Instant ab) {
    try {
      var tag = kalender.plusWerktage(kalender.kalendertag(ab), 1);
      return tag.atTime(ab.atZone(BERLIN).toLocalTime()).atZone(BERLIN).toInstant();
    } catch (KalenderjahrFehlt e) {
      return ab.plus(Duration.ofDays(1));
    }
  }
}
