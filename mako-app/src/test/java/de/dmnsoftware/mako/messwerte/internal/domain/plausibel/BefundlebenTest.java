package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.AUSREISSER;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.KORREKTURGRUND_FEHLT;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.LUECKE;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.NEGATIV;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.RUECKLAUF;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.VERBRAUCHSSPRUNG;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.VERSION_NACHTRAEGLICH_UNZULAESSIG;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BefundlebenTest {

  private static final Instant T0 = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant TAGESENDE = Instant.parse("2026-11-22T23:00:00Z");

  @Test
  void korrekturSchliesstWertbefundeImNeuenBereich() {
    var offen =
        List.of(
            offen(1, NEGATIV, T0, 7),
            offen(2, AUSREISSER, T0.plusSeconds(3600), 7),
            offen(3, KORREKTURGRUND_FEHLT, TAGESENDE.minusSeconds(900), 7),
            offen(4, NEGATIV, TAGESENDE, 7),
            offen(5, NEGATIV, T0.minusSeconds(900), 7),
            offen(6, VERSION_NACHTRAEGLICH_UNZULAESSIG, T0, 7),
            offen(7, LUECKE, T0, 7));

    assertThat(Plausibilisierung.nachKorrektur(offen, new Zeitraum(T0, TAGESENDE)))
        .extracting(OffenerBefund::id)
        .containsExactly(1L, 2L, 3L);
  }

  @Test
  void stornoSchliesstJedenBefundMitBeteiligterLieferung() {
    var offen =
        List.of(
            new OffenerBefund(1, RUECKLAUF, T0, TAGESENDE, 1, List.of(12L, 11L)),
            new OffenerBefund(2, VERBRAUCHSSPRUNG, T0, TAGESENDE, 1, List.of(13L, 12L, 11L)),
            new OffenerBefund(3, VERBRAUCHSSPRUNG, T0, TAGESENDE, 1, List.of(14L, 13L, 12L)),
            new OffenerBefund(4, NEGATIV, T0, TAGESENDE, 1, List.of(11L)));

    assertThat(Plausibilisierung.nachStorno(offen, 11))
        .extracting(OffenerBefund::id)
        .containsExactly(1L, 2L, 4L);
  }

  @Test
  void fehlenderKorrekturgrundUeberDieBetroffenenViertelstunden() {
    var befund =
        Plausibilisierung.korrekturgrundFehlt(
                5, List.of(T0.plusSeconds(1800), T0, T0.plusSeconds(900)))
            .orElseThrow();

    assertThat(befund.regel()).isEqualTo(KORREKTURGRUND_FEHLT);
    assertThat(befund.beginn()).isEqualTo(T0);
    assertThat(befund.ende()).isEqualTo(T0.plusSeconds(2700));
    assertThat(befund.anzahl()).isEqualTo(3);
    assertThat(befund.lieferungen()).containsExactly(5L);
    assertThat(Plausibilisierung.korrekturgrundFehlt(5, List.of())).isEmpty();
  }

  @Test
  void nachtraeglichUnzulaessigeVersion() {
    assertThat(Plausibilisierung.versionNachtraeglichUnzulaessig(5, List.of(T0)))
        .get()
        .extracting(Befund::regel, Befund::anzahl)
        .containsExactly(VERSION_NACHTRAEGLICH_UNZULAESSIG, 1);
    assertThat(Plausibilisierung.versionNachtraeglichUnzulaessig(5, List.of())).isEmpty();
  }

  @Test
  void lueckeAlsBefundOhneLieferung() {
    var befund = Plausibilisierung.luecke(new Zeitraum(T0, T0.plusSeconds(7200)));

    assertThat(befund.regel()).isEqualTo(LUECKE);
    assertThat(befund.anzahl()).isEqualTo(8);
    assertThat(befund.lieferungen()).isEmpty();
  }

  private static OffenerBefund offen(
      long id, Plausibilitaetsregel regel, Instant beginn, long lieferung) {
    return new OffenerBefund(id, regel, beginn, beginn.plusSeconds(900), 1, List.of(lieferung));
  }
}
