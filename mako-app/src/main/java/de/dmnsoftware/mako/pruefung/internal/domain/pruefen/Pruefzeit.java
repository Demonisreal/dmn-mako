package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

public record Pruefzeit(Clock uhr, Instant bis) {

  public static final Pruefzeit UNBEGRENZT =
      new Pruefzeit(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), Instant.MAX);

  public static final class Ueberschritten extends RuntimeException {

    Ueberschritten(Instant bis) {
      super("Prüfzeit bis " + bis + " überschritten", null, false, false);
    }
  }

  public void pruefe() {
    if (uhr.instant().isAfter(bis)) {
      throw new Ueberschritten(bis);
    }
  }
}
