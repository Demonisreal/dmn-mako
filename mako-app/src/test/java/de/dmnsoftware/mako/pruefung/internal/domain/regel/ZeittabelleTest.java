package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;

class ZeittabelleTest {

  private static final Instant ERSTER = Instant.parse("2025-10-26T01:00:00Z");
  private static final Instant LETZTER = Instant.parse("2028-03-26T01:00:00Z");

  @Property
  void tabelleStimmtMitDerZonenregelUeberein(
      @ForAll @LongRange(min = 0, max = 76_204_799) long sekunden) {
    var zeitpunkt = ERSTER.plusSeconds(sekunden);

    assertThat(Ausdruecke.ZEITTABELLE.sommerzeit(zeitpunkt))
        .isEqualTo(
            Wahrheit.von(ZoneId.of("Europe/Berlin").getRules().isDaylightSavings(zeitpunkt)));
  }

  @Test
  void grenzenGehoerenZumFolgendenAbschnitt() {
    var umstellung = Instant.parse("2026-03-29T01:00:00Z");

    assertThat(Ausdruecke.ZEITTABELLE.sommerzeit(umstellung.minusSeconds(1)))
        .isEqualTo(Wahrheit.FALSCH);
    assertThat(Ausdruecke.ZEITTABELLE.sommerzeit(umstellung)).isEqualTo(Wahrheit.WAHR);
  }

  @Test
  void ausserhalbDerTabelleIstNichtsBekannt() {
    assertThat(Ausdruecke.ZEITTABELLE.sommerzeit(ERSTER.minusSeconds(1)))
        .isEqualTo(Wahrheit.UNBEKANNT);
    assertThat(Ausdruecke.ZEITTABELLE.sommerzeit(LETZTER)).isEqualTo(Wahrheit.UNBEKANNT);
    assertThat(new Zeittabelle(List.of()).sommerzeit(ERSTER)).isEqualTo(Wahrheit.UNBEKANNT);
  }

  @Test
  void lueckenUndUeberlappungenWerdenAbgelehnt() {
    var winter = new Zeittabelle.Abschnitt(ERSTER, Instant.parse("2026-03-29T01:00:00Z"), false);
    var sommerMitLuecke =
        new Zeittabelle.Abschnitt(
            Instant.parse("2026-03-29T02:00:00Z"), Instant.parse("2026-10-25T01:00:00Z"), true);
    var sommerUeberlappend =
        new Zeittabelle.Abschnitt(
            Instant.parse("2026-03-29T00:00:00Z"), Instant.parse("2026-10-25T01:00:00Z"), true);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Zeittabelle(List.of(winter, sommerMitLuecke)));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Zeittabelle(List.of(sommerUeberlappend, winter)));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Zeittabelle.Abschnitt(ERSTER, ERSTER, true));
  }
}
