package de.dmnsoftware.kalender;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

class WerktagskalenderEigenschaftenTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  private static final LocalDate ANFANG = LocalDate.of(2026, 1, 1);

  @Property
  void fristEndetAufEinemWerktag(
      @ForAll("fristbeginne") LocalDate tag, @ForAll @IntRange(min = 1, max = 20) int anzahl) {
    assertThat(KALENDER.istWerktag(KALENDER.plusWerktage(tag, anzahl))).isTrue();
  }

  @Property
  void zwischenBeginnUndEndeLiegenGenauAnzahlWerktage(
      @ForAll("fristbeginne") LocalDate tag, @ForAll @IntRange(min = 1, max = 20) int anzahl) {
    var ende = KALENDER.plusWerktage(tag, anzahl);

    assertThat(tag.plusDays(1).datesUntil(ende.plusDays(1)).filter(KALENDER::istWerktag))
        .hasSize(anzahl);
  }

  @Property
  void einWerktagMehrEndetStrengSpaeter(
      @ForAll("fristbeginne") LocalDate tag, @ForAll @IntRange(min = 1, max = 19) int anzahl) {
    assertThat(KALENDER.plusWerktage(tag, anzahl + 1)).isAfter(KALENDER.plusWerktage(tag, anzahl));
  }

  @Property
  void teilfristenLassenSichAneinanderreihen(
      @ForAll("fristbeginne") LocalDate tag,
      @ForAll @IntRange(max = 10) int erste,
      @ForAll @IntRange(max = 10) int zweite) {
    assertThat(KALENDER.plusWerktage(KALENDER.plusWerktage(tag, erste), zweite))
        .isEqualTo(KALENDER.plusWerktage(tag, erste + zweite));
  }

  @Property
  void letzterWerktagVorDemNaechstenLiegtNichtNachDemTag(@ForAll("tage") LocalDate tag) {
    assertThat(KALENDER.letzterWerktagVor(KALENDER.naechsterWerktag(tag))).isBeforeOrEqualTo(tag);
  }

  @Property
  void vonEinemWerktagAusHebenSichVorUndZurueckAuf(@ForAll("werktage") LocalDate tag) {
    assertThat(KALENDER.letzterWerktagVor(KALENDER.naechsterWerktag(tag))).isEqualTo(tag);
  }

  @Provide
  Arbitrary<LocalDate> tage() {
    return zwischen(ANFANG, LocalDate.of(2027, 12, 29));
  }

  @Provide
  Arbitrary<LocalDate> fristbeginne() {
    return zwischen(ANFANG, LocalDate.of(2027, 11, 30));
  }

  @Provide
  Arbitrary<LocalDate> werktage() {
    return fristbeginne().filter(KALENDER::istWerktag);
  }

  private static Arbitrary<LocalDate> zwischen(LocalDate von, LocalDate bis) {
    return Arbitraries.longs().between(0, ChronoUnit.DAYS.between(von, bis)).map(von::plusDays);
  }
}
