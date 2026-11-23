package de.dmnsoftware.kalender;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.HashSet;
import java.util.List;

public record Kalenderjahr(Year jahr, List<Feiertag> feiertage) {

  private static final List<MonthDay> PFLICHTTAGE =
      List.of(
          MonthDay.of(1, 1),
          MonthDay.of(12, 24),
          MonthDay.of(12, 25),
          MonthDay.of(12, 26),
          MonthDay.of(12, 31));

  public Kalenderjahr {
    feiertage = List.copyOf(feiertage);
    var tage = new HashSet<LocalDate>();
    for (var feiertag : feiertage) {
      if (!Year.from(feiertag.datum()).equals(jahr)) {
        throw new IllegalArgumentException(feiertag.datum() + " gehört nicht ins Jahr " + jahr);
      }
      if (!tage.add(feiertag.datum())) {
        throw new IllegalArgumentException(feiertag.datum() + " steht doppelt im Jahr " + jahr);
      }
    }
    for (var pflichttag : PFLICHTTAGE) {
      var tag = jahr.atMonthDay(pflichttag);
      if (!tage.contains(tag)) {
        throw new IllegalArgumentException(tag + " fehlt im Jahr " + jahr);
      }
    }
  }
}
