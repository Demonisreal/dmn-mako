package de.dmnsoftware.mako.prozesse.internal.domain.frist;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.function.Function;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

class FristenEigenschaftenTest {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  private static final Fristenrechner RECHNER = new Fristenrechner(KALENDER);

  @Property
  void stichzeitLiegtAnEinemWerktagNachDemUez(@ForAll("zeitpunkte") Instant uez) {
    var frist = faellig(RECHNER.antwortNetzbetreiber(uez));

    assertThat(KALENDER.istWerktag(KALENDER.kalendertag(frist))).isTrue();
    assertThat(frist).isAfter(uez);
  }

  @Property
  void zwischenUebertragungstagUndStichtagLiegtKeinWerktag(@ForAll("zeitpunkte") Instant uez) {
    var uet = KALENDER.kalendertag(uez);
    var stichtag = KALENDER.kalendertag(faellig(RECHNER.antwortNetzbetreiber(uez)));

    assertThat(stichtag).isAfter(uet);
    assertThat(uet.plusDays(1).datesUntil(stichtag).filter(KALENDER::istWerktag)).isEmpty();
  }

  @Property
  void gleicherKalendertagErgibtDieselbeStichzeit(
      @ForAll("zeitpunkte") Instant uez, @ForAll @IntRange(max = 82_799) int sekunden) {
    var tagesbeginn = KALENDER.kalendertag(uez).atStartOfDay(BERLIN).toInstant();
    var amSelbenTag = tagesbeginn.plusSeconds(sekunden);

    assertThat(RECHNER.antwortNetzbetreiber(amSelbenTag))
        .isEqualTo(RECHNER.antwortNetzbetreiber(uez));
  }

  @Property
  void spaetererUezErgibtNieEineFruehereStichzeit(
      @ForAll("zeitpunkte") Instant einer, @ForAll("zeitpunkte") Instant anderer) {
    var frueher = einer.isBefore(anderer) ? einer : anderer;
    var spaeter = einer.isBefore(anderer) ? anderer : einer;

    assertThat(faellig(RECHNER.antwortNetzbetreiber(spaeter)))
        .isAfterOrEqualTo(faellig(RECHNER.antwortNetzbetreiber(frueher)));
  }

  @Property
  void inBerlinIstEsGenauDieGeforderteUhrzeit(@ForAll("tage") LocalDate uet) {
    assertThat(uhrzeit(RECHNER.anfrageBeendigung(uet))).isEqualTo(LocalTime.of(7, 0));
    assertThat(uhrzeit(RECHNER.antwortAltlieferant(uet))).isEqualTo(LocalTime.of(9, 0));
    assertThat(uhrzeit(RECHNER.beendigung(uet))).isEqualTo(LocalTime.NOON);
    assertThat(uhrzeit(RECHNER.antwortNetzbetreiber(uet.atStartOfDay(BERLIN).toInstant())))
        .isEqualTo(LocalTime.of(11, 0));
  }

  @Property
  void alleStichzeitenDesLieferendesFallenAufDenselbenWerktag(@ForAll("tage") LocalDate uet) {
    Function<Fristergebnis, LocalDate> tag = frist -> KALENDER.kalendertag(faellig(frist));

    assertThat(tag.apply(RECHNER.antwortAltlieferant(uet)))
        .isEqualTo(tag.apply(RECHNER.anfrageBeendigung(uet)))
        .isEqualTo(tag.apply(RECHNER.beendigung(uet)))
        .isEqualTo(KALENDER.naechsterWerktag(uet));
  }

  @Property
  void aperakFruehestensNach45Minuten(@ForAll("zeitpunkte") Instant uez) {
    var frist = (Faellig) RECHNER.aperak(uez);

    assertThat(Duration.between(uez, frist.faelligUm()))
        .isGreaterThanOrEqualTo(Duration.ofMinutes(45));
    assertThat(frist.erinnernUm()).contains(frist.faelligUm().minus(Duration.ofMinutes(15)));
  }

  @Provide
  Arbitrary<Instant> zeitpunkte() {
    var von = Instant.parse("2025-01-01T00:00:00Z");
    var bis = Instant.parse("2027-12-28T23:00:00Z");
    return Arbitraries.longs()
        .between(0, Duration.between(von, bis).toSeconds())
        .map(von::plusSeconds);
  }

  @Provide
  Arbitrary<LocalDate> tage() {
    var von = LocalDate.of(2025, 1, 1);
    return Arbitraries.longs()
        .between(0, ChronoUnit.DAYS.between(von, LocalDate.of(2027, 12, 29)))
        .map(von::plusDays);
  }

  private static Instant faellig(Fristergebnis frist) {
    return ((Faellig) frist).faelligUm();
  }

  private static LocalTime uhrzeit(Fristergebnis frist) {
    return faellig(frist).atZone(BERLIN).toLocalTime();
  }
}
