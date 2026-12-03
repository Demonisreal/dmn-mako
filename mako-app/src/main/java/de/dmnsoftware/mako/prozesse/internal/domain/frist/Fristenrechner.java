package de.dmnsoftware.mako.prozesse.internal.domain.frist;

import de.dmnsoftware.kalender.KalenderjahrFehlt;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

public final class Fristenrechner {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private static final Duration VERSAND = Duration.ofMinutes(15);

  private static final Duration APERAK = Duration.ofMinutes(45);

  private static final Duration APERAK_VORLAUF = Duration.ofMinutes(15);

  private final Werktagskalender kalender;

  public Fristenrechner(Werktagskalender kalender) {
    this.kalender = kalender;
  }

  public Fristergebnis versand(Instant angelegtUm) {
    return new Faellig(angelegtUm.plus(VERSAND), Optional.empty());
  }

  public Fristergebnis aperak(Instant uebertragungszeitpunkt) {
    var eingang = uebertragungszeitpunkt.atZone(DEUTSCHE_ZEIT);
    var faellig =
        eingang.getDayOfWeek() == DayOfWeek.SATURDAY
            ? eingang
                .toLocalDate()
                .plusDays(1)
                .atTime(LocalTime.NOON)
                .atZone(DEUTSCHE_ZEIT)
                .toInstant()
            : uebertragungszeitpunkt.plus(APERAK);
    return new Faellig(faellig, Optional.of(faellig.minus(APERAK_VORLAUF)));
  }

  public Fristergebnis antwortNetzbetreiber(Instant uebertragungszeitpunkt) {
    return stichzeit(
        kalender.kalendertag(uebertragungszeitpunkt),
        LocalTime.of(11, 0),
        Optional.of(LocalTime.of(10, 0)));
  }

  public Fristergebnis anfrageBeendigung(LocalDate uebertragungstagAnmeldung) {
    return stichzeit(uebertragungstagAnmeldung, LocalTime.of(7, 0), Optional.empty());
  }

  public Fristergebnis antwortAltlieferant(LocalDate uebertragungstagAnmeldung) {
    return stichzeit(
        uebertragungstagAnmeldung, LocalTime.of(9, 0), Optional.of(LocalTime.of(8, 0)));
  }

  public Fristergebnis beendigung(LocalDate uebertragungstagAnmeldung) {
    return stichzeit(uebertragungstagAnmeldung, LocalTime.NOON, Optional.empty());
  }

  public Fristergebnis lieferbeginnFruehestens(LocalDate heute) {
    try {
      return new Faellig(
          tagesbeginn(kalender.naechsterWerktag(heute).plusDays(1)), Optional.empty());
    } catch (KalenderjahrFehlt e) {
      return new KalenderLuecke(e.jahr());
    }
  }

  public Fristergebnis schlusswert(LocalDate zuordnungsende, Messtechnik messtechnik) {
    var letzterTag =
        zuordnungsende.plusDays(
            switch (messtechnik) {
              case IMS -> 5;
              case KME_MME, UNBEKANNT -> 28;
            });
    return new Faellig(tagesbeginn(letzterTag.plusDays(1)), Optional.of(tagesbeginn(letzterTag)));
  }

  private Fristergebnis stichzeit(
      LocalDate uebertragungstag, LocalTime uhrzeit, Optional<LocalTime> erinnerung) {
    try {
      var werktag = kalender.naechsterWerktag(uebertragungstag);
      return new Faellig(
          werktag.atTime(uhrzeit).atZone(DEUTSCHE_ZEIT).toInstant(),
          erinnerung.map(zeit -> werktag.atTime(zeit).atZone(DEUTSCHE_ZEIT).toInstant()));
    } catch (KalenderjahrFehlt e) {
      return new KalenderLuecke(e.jahr());
    }
  }

  private static Instant tagesbeginn(LocalDate tag) {
    return tag.atStartOfDay(DEUTSCHE_ZEIT).toInstant();
  }
}
