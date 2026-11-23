package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZoneId;

public record Toleranzfenster(
    MonthDay vonTag, LocalTime vonZeit, MonthDay bisTag, LocalTime bisZeit) {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  public boolean umfasst(Instant zeitpunkt) {
    var lokal = LocalDateTime.ofInstant(zeitpunkt, BERLIN);
    return umfasst(lokal, lokal.getYear()) || umfasst(lokal, lokal.getYear() - 1);
  }

  private boolean umfasst(LocalDateTime lokal, int jahr) {
    var von = vonTag.atYear(jahr).atTime(vonZeit);
    var bis = bisTag.atYear(jahr).atTime(bisZeit);
    if (bis.isBefore(von)) {
      bis = bis.plusYears(1);
    }
    return !lokal.isBefore(von) && lokal.isBefore(bis);
  }
}
