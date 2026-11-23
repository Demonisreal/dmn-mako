package de.dmnsoftware.kalender;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public record Stromtag(LocalDate datum) {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  public static Stromtag von(Instant zeitpunkt) {
    return new Stromtag(LocalDate.ofInstant(zeitpunkt, DEUTSCHE_ZEIT));
  }

  public Instant beginn() {
    return datum.atStartOfDay(DEUTSCHE_ZEIT).toInstant();
  }

  public Instant ende() {
    return datum.plusDays(1).atStartOfDay(DEUTSCHE_ZEIT).toInstant();
  }

  public int viertelstunden() {
    return (int) Duration.between(beginn(), ende()).dividedBy(VIERTELSTUNDE);
  }
}
