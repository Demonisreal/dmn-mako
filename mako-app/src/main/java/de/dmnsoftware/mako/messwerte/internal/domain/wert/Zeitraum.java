package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import java.time.Duration;
import java.time.Instant;

public record Zeitraum(Instant beginn, Instant ende) {

  public static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  public Zeitraum {
    if (ende.isBefore(beginn)) {
      throw new IllegalArgumentException("Zeitraum endet vor dem Beginn: " + beginn + " " + ende);
    }
  }

  public boolean ueberschneidet(Zeitraum anderer) {
    return beginn.isBefore(anderer.ende) && anderer.beginn.isBefore(ende);
  }

  public boolean enthaelt(Zeitraum anderer) {
    return !anderer.beginn.isBefore(beginn) && !anderer.ende.isAfter(ende);
  }

  public int viertelstunden() {
    return Math.toIntExact(Duration.between(beginn, ende).dividedBy(VIERTELSTUNDE));
  }
}
