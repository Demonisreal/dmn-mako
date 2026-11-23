package de.dmnsoftware.edifact.syntax;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SegmentTest {

  @ParameterizedTest
  @ValueSource(strings = {"", "UN", "UNBB", "unb", "1NB", "UNA"})
  void kennungMussDreiZeichenHaben(String tag) {
    assertThatIllegalArgumentException().isThrownBy(() -> new Segment(tag));
  }

  @Test
  void datenelementBrauchtMindestensEineKomponente() {
    assertThatIllegalArgumentException().isThrownBy(() -> new Datenelement(List.of()));
  }

  @Test
  void fehlendeElementeUndKomponentenSindLeer() {
    var loc = new Segment("LOC", Datenelement.of("Z16"), Datenelement.of("51234567895"));

    assertThat(loc.qualifier()).isEqualTo("Z16");
    assertThat(loc.komponente(1, 0)).isEqualTo("51234567895");
    assertThat(loc.komponente(1, 3)).isEmpty();
    assertThat(loc.element(5)).isEqualTo(Datenelement.LEER);
  }

  @Test
  void gekuerztLaesstLeereEnden() {
    var nad =
        new Segment(
            "NAD",
            Datenelement.of("MS"),
            Datenelement.of("9900000000003", "", "293", "", ""),
            Datenelement.of(""),
            Datenelement.of("", ""));

    assertThat(nad.gekuerzt().alsText(Trennzeichen.STANDARD))
        .isEqualTo("NAD+MS+9900000000003::293'");
  }

  @Test
  void gekuerztMitLauterLeerenElementenLaesstNurDieKennung() {
    var leer = new Segment("FTX", Datenelement.of("", ""), Datenelement.LEER, Datenelement.of(""));

    assertThat(leer.gekuerzt()).isEqualTo(new Segment("FTX"));
    assertThat(leer.gekuerzt().alsText(Trennzeichen.STANDARD)).isEqualTo("FTX'");
  }

  @Test
  void gekuerztBehaeltLeereElementeInDerMitte() {
    var sts = new Segment("STS", Datenelement.of("7"), Datenelement.of(""), Datenelement.of("E03"));

    assertThat(sts.gekuerzt()).isEqualTo(sts);
  }

  @Test
  void textGibtTrennzeichenFrei() {
    var ftx = new Segment("FTX", Datenelement.of("AAO"), Datenelement.of("a:b+c'd?e"));

    assertThat(ftx.alsText(Trennzeichen.STANDARD)).isEqualTo("FTX+AAO+a?:b?+c?'d??e'");
  }
}
