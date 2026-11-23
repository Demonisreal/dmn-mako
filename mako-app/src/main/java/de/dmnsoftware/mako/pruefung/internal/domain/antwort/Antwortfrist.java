package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.kalender.Werktagskalender;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

public final class Antwortfrist {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
  private static final LocalTime MITTAG = LocalTime.NOON;

  private Antwortfrist() {}

  public static Frist fuer(
      Antwortart art,
      Optional<String> nachrichtentyp,
      Instant eingang,
      Werktagskalender kalender,
      List<Toleranzfenster> toleranz) {
    var tag = kalender.kalendertag(eingang);
    boolean samstag = tag.getDayOfWeek() == DayOfWeek.SATURDAY;
    boolean utilmd = nachrichtentyp.map("UTILMD"::equals).orElse(true);
    var faellig =
        switch (art) {
          case CONTRL ->
              eingang.plus(utilmd && !samstag ? Duration.ofMinutes(15) : Duration.ofHours(6));
          case APERAK -> {
            if (utilmd) {
              yield samstag
                  ? tag.plusDays(1).atTime(MITTAG).atZone(BERLIN).toInstant()
                  : eingang.plus(Duration.ofMinutes(45));
            }
            yield kalender.naechsterWerktag(tag).atTime(MITTAG).atZone(BERLIN).toInstant();
          }
        };
    return new Frist(faellig, toleranz.stream().anyMatch(fenster -> fenster.umfasst(eingang)));
  }
}
