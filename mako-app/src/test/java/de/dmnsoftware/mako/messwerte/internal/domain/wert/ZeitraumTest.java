package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ZeitraumTest {

  private static final Instant BEGINN = Instant.parse("2026-10-24T22:00:00Z");

  @Test
  void tagDerZeitumstellungHat100ViertelstundenInUtc() {
    assertThat(new Zeitraum(BEGINN, Instant.parse("2026-10-25T23:00:00Z")).viertelstunden())
        .isEqualTo(100);
  }

  @Test
  void ueberschneidungIstHalboffen() {
    var erster = new Zeitraum(BEGINN, BEGINN.plusSeconds(900));
    var anschluss = new Zeitraum(BEGINN.plusSeconds(900), BEGINN.plusSeconds(1800));
    var darin = new Zeitraum(BEGINN.plusSeconds(300), BEGINN.plusSeconds(600));

    assertThat(erster.ueberschneidet(anschluss)).isFalse();
    assertThat(erster.ueberschneidet(darin)).isTrue();
    assertThat(darin.ueberschneidet(erster)).isTrue();
    assertThat(erster.enthaelt(darin)).isTrue();
    assertThat(erster.enthaelt(erster)).isTrue();
    assertThat(darin.enthaelt(erster)).isFalse();
  }

  @Test
  void endeVorDemBeginnIstUngueltig() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Zeitraum(BEGINN, BEGINN.minusSeconds(1)));
    assertThat(new Zeitraum(BEGINN, BEGINN).viertelstunden()).isZero();
  }
}
