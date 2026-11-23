package de.dmnsoftware.kalender;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

class StromtagEigenschaftenTest {

  private static final LocalDate ANFANG = LocalDate.of(1990, 1, 1);
  private static final LocalDate ENDE = LocalDate.of(2060, 12, 31);

  @Property
  void einTagHat92Oder96Oder100Viertelstunden(@ForAll("tage") LocalDate datum) {
    assertThat(new Stromtag(datum).viertelstunden()).isIn(92, 96, 100);
  }

  @Property
  void einTagEndetWoDerNaechsteBeginnt(@ForAll("tage") LocalDate datum) {
    assertThat(new Stromtag(datum).ende()).isEqualTo(new Stromtag(datum.plusDays(1)).beginn());
  }

  @Property
  void einJahrHat96ViertelstundenJeTag(@ForAll @IntRange(min = 1990, max = 2060) int jahr) {
    var anfang = LocalDate.of(jahr, 1, 1);

    var summe =
        anfang
            .datesUntil(anfang.plusYears(1))
            .mapToInt(datum -> new Stromtag(datum).viertelstunden())
            .sum();

    assertThat(summe).isEqualTo(96 * Year.of(jahr).length());
  }

  @Property
  void derBeginnGehoertZumEigenenTag(@ForAll("tage") LocalDate datum) {
    var tag = new Stromtag(datum);

    assertThat(Stromtag.von(tag.beginn())).isEqualTo(tag);
  }

  @Property
  void jedeViertelstundeDesTagesGehoertZumTag(
      @ForAll("tage") LocalDate datum, @ForAll @LongRange(min = 0, max = 91) long viertelstunde) {
    var tag = new Stromtag(datum);

    assertThat(Stromtag.von(tag.beginn().plus(Duration.ofMinutes(15).multipliedBy(viertelstunde))))
        .isEqualTo(tag);
  }

  @Property
  void dasEndeGehoertZumNaechstenTag(@ForAll("tage") LocalDate datum) {
    assertThat(Stromtag.von(new Stromtag(datum).ende())).isEqualTo(new Stromtag(datum.plusDays(1)));
  }

  @Provide
  Arbitrary<LocalDate> tage() {
    return Arbitraries.longs()
        .between(0, ChronoUnit.DAYS.between(ANFANG, ENDE))
        .map(ANFANG::plusDays);
  }
}
