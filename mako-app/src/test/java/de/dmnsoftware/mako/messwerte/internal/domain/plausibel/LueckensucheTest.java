package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

class LueckensucheTest {

  private static final Instant T0 = Instant.parse("2026-11-01T23:00:00Z");

  @Test
  void lueckeZwischenZweiLieferungen() {
    var abdeckung = List.of(tage(0, 1), tage(3, 4), tage(1, 2));

    assertThat(Lueckensuche.luecken(abdeckung)).containsExactly(tage(2, 3));
  }

  @Test
  void anschliessendeUndUeberlappendeZeitraeumeHabenKeineLuecke() {
    var abdeckung = List.of(tage(0, 2), tage(1, 3), tage(3, 4));

    assertThat(Lueckensuche.vereinigen(abdeckung)).containsExactly(tage(0, 4));
    assertThat(Lueckensuche.luecken(abdeckung)).isEmpty();
  }

  @Test
  void lueckeIstGeschlossenWennSieGanzAbgedecktIst() {
    var luecke = tage(2, 3);

    assertThat(Lueckensuche.geschlossen(luecke, List.of(tage(0, 2), tage(3, 4)))).isFalse();
    assertThat(Lueckensuche.geschlossen(luecke, List.of(tage(0, 2), tage(2, 4)))).isTrue();
    assertThat(
            Lueckensuche.geschlossen(
                luecke, List.of(tage(0, 2), new Zeitraum(tag(2), tag(3).minusSeconds(900)))))
        .isFalse();
  }

  @Property
  void lueckenUndAbdeckungFuellenDieHuelleOhneUeberschneidung(
      @ForAll("abdeckungen") List<Zeitraum> abdeckung) {
    var vereinigt = Lueckensuche.vereinigen(abdeckung);
    var luecken = Lueckensuche.luecken(abdeckung);
    var alles = new ArrayList<Zeitraum>(vereinigt);
    alles.addAll(luecken);

    assertThat(Lueckensuche.vereinigen(alles)).containsExactly(huelle(abdeckung));
    assertThat(luecken)
        .allSatisfy(luecke -> assertThat(abdeckung).noneMatch(luecke::ueberschneidet));
    assertThat(luecken).allSatisfy(luecke -> assertThat(luecke.viertelstunden()).isPositive());
    assertThat(luecken)
        .noneMatch(luecke -> Lueckensuche.geschlossen(luecke, abdeckung))
        .allMatch(luecke -> Lueckensuche.geschlossen(luecke, alles));
  }

  @Provide
  Arbitrary<List<Zeitraum>> abdeckungen() {
    var viertelstunde = Arbitraries.integers().between(0, 400);
    return Combinators.combine(viertelstunde, Arbitraries.integers().between(1, 100))
        .as((beginn, laenge) ->
            new Zeitraum(
                T0.plus(Zeitraum.VIERTELSTUNDE.multipliedBy(beginn)),
                T0.plus(Zeitraum.VIERTELSTUNDE.multipliedBy(beginn + laenge))))
        .list()
        .ofMinSize(1)
        .ofMaxSize(8);
  }

  private static Zeitraum huelle(List<Zeitraum> abdeckung) {
    return new Zeitraum(
        abdeckung.stream().map(Zeitraum::beginn).min(Instant::compareTo).orElseThrow(),
        abdeckung.stream().map(Zeitraum::ende).max(Instant::compareTo).orElseThrow());
  }

  private static Zeitraum tage(int von, int bis) {
    return new Zeitraum(tag(von), tag(bis));
  }

  private static Instant tag(int tag) {
    return T0.plus(Duration.ofDays(tag));
  }
}
