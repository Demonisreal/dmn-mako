package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

public final class Vergleichstag {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private Vergleichstag() {}

  public static Optional<Instant> fuer(Instant beginn) {
    var ortszeit = beginn.atZone(DEUTSCHE_ZEIT);
    var vorwoche = ortszeit.minusWeeks(1);
    if (!vorwoche.toLocalTime().equals(ortszeit.toLocalTime())) {
      return Optional.empty();
    }
    return Optional.of(vorwoche.toInstant());
  }

  public static Zeitraum bereich(Zeitraum luecke) {
    return new Zeitraum(
        luecke.beginn().minus(Duration.ofDays(8)), luecke.ende().minus(Duration.ofDays(6)));
  }
}
