package de.dmnsoftware.kalender;

import static java.util.stream.Collectors.toUnmodifiableSet;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class Werktagskalender {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final Map<Year, Set<LocalDate>> feiertage;

  public Werktagskalender(Collection<Kalenderjahr> jahre) {
    var nachJahr = new HashMap<Year, Set<LocalDate>>();
    for (var jahr : jahre) {
      var tage = jahr.feiertage().stream().map(Feiertag::datum).collect(toUnmodifiableSet());
      if (nachJahr.putIfAbsent(jahr.jahr(), tage) != null) {
        throw new IllegalArgumentException(jahr.jahr() + " steht doppelt im Kalender");
      }
    }
    feiertage = Map.copyOf(nachJahr);
  }

  public LocalDate kalendertag(Instant zeitpunkt) {
    return LocalDate.ofInstant(zeitpunkt, DEUTSCHE_ZEIT);
  }

  public boolean istWerktag(LocalDate tag) {
    var feiertageImJahr = feiertageIm(Year.from(tag));
    return switch (tag.getDayOfWeek()) {
      case SATURDAY, SUNDAY -> false;
      default -> !feiertageImJahr.contains(tag);
    };
  }

  public LocalDate naechsterWerktag(LocalDate tag) {
    return Stream.iterate(tag.plusDays(1), d -> d.plusDays(1))
        .filter(this::istWerktag)
        .findFirst()
        .orElseThrow();
  }

  public LocalDate letzterWerktagVor(LocalDate tag) {
    return Stream.iterate(tag.minusDays(1), d -> d.minusDays(1))
        .filter(this::istWerktag)
        .findFirst()
        .orElseThrow();
  }

  public LocalDate plusWerktage(LocalDate tag, int anzahl) {
    if (anzahl < 0) {
      throw new IllegalArgumentException("Werktage werden nur vorwärts gezählt, nicht " + anzahl);
    }
    feiertageIm(Year.from(tag));
    var ziel = tag;
    for (int i = 0; i < anzahl; i++) {
      ziel = naechsterWerktag(ziel);
    }
    return ziel;
  }

  private Set<LocalDate> feiertageIm(Year jahr) {
    var tage = feiertage.get(jahr);
    if (tage == null) {
      throw new KalenderjahrFehlt(jahr);
    }
    return tage;
  }
}
