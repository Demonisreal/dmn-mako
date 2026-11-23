package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.BigRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Scale;
import org.junit.jupiter.api.Test;

class ErsatzwertbildungTest {

  private static final Instant T0 = Instant.parse("2026-11-17T23:00:00Z");
  private static final Ersatzgrenzen GRENZEN = new Ersatzgrenzen(8, Duration.ofDays(7));

  private final Ersatzwertbildung bildung = new Ersatzwertbildung(GRENZEN);

  @Test
  void kurzeLueckeWirdLinearInterpoliert() {
    var ersatz =
        bildung.bilden(
            viertelstunden(0, 3),
            Optional.of(new BigDecimal("1.00")),
            Optional.of(new BigDecimal("2.00")),
            Map.of());

    assertThat(ersatz)
        .containsExactly(
            new Ersatzwert(T0, new BigDecimal("1.25"), Ersatzverfahren.INTERPOLATION),
            new Ersatzwert(viertelstunde(1), new BigDecimal("1.50"), Ersatzverfahren.INTERPOLATION),
            new Ersatzwert(
                viertelstunde(2), new BigDecimal("1.75"), Ersatzverfahren.INTERPOLATION));
  }

  @Test
  void interpolationRundetAufDieGroessteSkalaHalbGerade() {
    assertThat(Interpolation.werte(new BigDecimal("1.0"), new BigDecimal("2"), 3))
        .containsExactly(new BigDecimal("1.2"), new BigDecimal("1.5"), new BigDecimal("1.8"));
    assertThat(Interpolation.werte(new BigDecimal("0"), new BigDecimal("1"), 1))
        .containsExactly(new BigDecimal("0"));
  }

  @Test
  void ohneNachbarnKeineInterpolation() {
    assertThat(
            bildung.bilden(
                viertelstunden(0, 2), Optional.empty(), Optional.of(BigDecimal.ONE), Map.of()))
        .isEmpty();
    assertThat(
            bildung.bilden(
                viertelstunden(0, 2), Optional.of(BigDecimal.ONE), Optional.empty(), Map.of()))
        .isEmpty();
  }

  @Test
  void achtViertelstundenNochInterpolieren() {
    var ersatz =
        bildung.bilden(
            viertelstunden(0, 8),
            Optional.of(BigDecimal.ZERO),
            Optional.of(BigDecimal.TEN),
            vorwoche(0, 8));

    assertThat(ersatz)
        .hasSize(8)
        .allMatch(wert -> wert.verfahren() == Ersatzverfahren.INTERPOLATION);
  }

  @Test
  void neunViertelstundenNehmenDenVergleichstag() {
    var ersatz =
        bildung.bilden(
            viertelstunden(0, 9),
            Optional.of(BigDecimal.ZERO),
            Optional.of(BigDecimal.TEN),
            vorwoche(0, 9));

    assertThat(ersatz)
        .hasSize(9)
        .allMatch(wert -> wert.verfahren() == Ersatzverfahren.VERGLEICHSTAG);
    assertThat(ersatz.getFirst().wert()).isEqualByComparingTo("100");
    assertThat(ersatz.getLast().wert()).isEqualByComparingTo("108");
  }

  @Test
  void fehlenderVergleichswertWirdInterpoliertWennBeideNachbarnDaSind() {
    var vergleich = new HashMap<>(vorwoche(0, 9));
    vergleich.remove(viertelstunde(4).minus(Duration.ofDays(7)));

    var mitNachbarn =
        bildung.bilden(
            viertelstunden(0, 9),
            Optional.of(BigDecimal.ZERO),
            Optional.of(BigDecimal.TEN),
            vergleich);
    var ohneNachbarn =
        bildung.bilden(viertelstunden(0, 9), Optional.empty(), Optional.empty(), vergleich);

    assertThat(mitNachbarn).hasSize(9);
    assertThat(mitNachbarn.get(4))
        .isEqualTo(
            new Ersatzwert(viertelstunde(4), new BigDecimal("5"), Ersatzverfahren.INTERPOLATION));
    assertThat(ohneNachbarn).hasSize(8).noneMatch(wert -> wert.beginn().equals(viertelstunde(4)));
  }

  @Test
  void siebenTageNochMitVergleichstagLaengerNicht() {
    var siebenTage = new Zeitraum(T0, T0.plus(Duration.ofDays(7)));
    var laenger = new Zeitraum(T0, T0.plus(Duration.ofDays(7)).plus(Zeitraum.VIERTELSTUNDE));

    assertThat(
            bildung.bilden(
                siebenTage, Optional.of(BigDecimal.ONE), Optional.of(BigDecimal.ONE), Map.of()))
        .hasSize(672);
    assertThat(
            bildung.bilden(
                laenger, Optional.of(BigDecimal.ONE), Optional.of(BigDecimal.ONE), Map.of()))
        .isEmpty();
  }

  @Property
  void interpolierteWerteLiegenZwischenDenNachbarn(
      @ForAll @BigRange(min = "-1000", max = "1000") @Scale(3) BigDecimal davor,
      @ForAll @BigRange(min = "-1000", max = "1000") @Scale(3) BigDecimal danach,
      @ForAll @IntRange(min = 1, max = 8) int anzahl) {
    var werte = Interpolation.werte(davor, danach, anzahl);
    var kleiner = davor.min(danach);
    var groesser = davor.max(danach);

    assertThat(werte).hasSize(anzahl);
    assertThat(werte)
        .allSatisfy(wert -> {
          assertThat(wert.scale()).isEqualTo(3);
          assertThat(wert).isBetween(kleiner, groesser);
        });
    assertThat(werte)
        .isSortedAccordingTo(
            davor.compareTo(danach) <= 0 ? BigDecimal::compareTo : (a, b) -> b.compareTo(a));
  }

  private static Map<Instant, BigDecimal> vorwoche(int von, int bis) {
    var werte = new HashMap<Instant, BigDecimal>();
    for (int i = von; i < bis; i++) {
      werte.put(viertelstunde(i).minus(Duration.ofDays(7)), BigDecimal.valueOf(100 + i));
    }
    return werte;
  }

  private static Zeitraum viertelstunden(int von, int bis) {
    return new Zeitraum(viertelstunde(von), viertelstunde(bis));
  }

  private static Instant viertelstunde(int i) {
    return T0.plus(Zeitraum.VIERTELSTUNDE.multipliedBy(i));
  }
}
