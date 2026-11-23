package de.dmnsoftware.edifact.kennung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class WeitereKennungenTest {

  private static final String MELO = "DE0012345678900000000000000000042";

  @Test
  void meloIdHat33ZeichenUndBeginntMitDe() {
    assertThat(new MeloId(MELO).id()).hasSize(33);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "AT0012345678900000000000000000042",
        "DE001234567890000000000000000004",
        "DE00123456789000000000000000000420",
        "DE0012345678900000000000000000o42"
      })
  void ungueltigeMeloId(String id) {
    assertThatIllegalArgumentException().isThrownBy(() -> new MeloId(id));
  }

  @Test
  void meldepunktUnterscheidetMaloUndMelo() {
    assertThat(Meldepunkt.aus(MELO)).isEqualTo(new MeloId(MELO));
    assertThat(Meldepunkt.aus("51234567895")).isEqualTo(new MaloId("51234567895"));
    assertThatIllegalArgumentException().isThrownBy(() -> Meldepunkt.aus("DE123"));
  }

  @Test
  void pruefidentifikatorAusText() {
    assertThat(Pruefidentifikator.aus("55001")).isEqualTo(new Pruefidentifikator(55001));
    assertThat(new Pruefidentifikator(13025).alsText()).isEqualTo("13025");
  }

  @ParameterizedTest
  @ValueSource(strings = {"5500", "550011", "05001", "5500a", "-5500", "+5500"})
  void pruefidentifikatorIstGenauFuenfstellig(String text) {
    assertThatIllegalArgumentException().isThrownBy(() -> Pruefidentifikator.aus(text));
  }

  @Test
  void asciiVerfahrenRechnetDasBeispielDerAnwendungshilfe() {
    assertThat(Pruefziffernverfahren.ASCII.pruefziffer("A113735592")).isEqualTo(5);
  }

  @Test
  void asciiVerfahrenNimmtNullStattZehn() {
    assertThat(Pruefziffernverfahren.ASCII.pruefziffer("E000000010")).isEqualTo(0);
  }

  @Test
  void ressourcenUndNetzlokationMitPruefziffer() {
    assertThat(NeloId.mitPruefziffer("E1137355AZ").id()).isEqualTo("E1137355AZ9");
    assertThat(TrId.mitPruefziffer("D113735592").id()).isEqualTo("D1137355922");
    assertThat(SrId.mitPruefziffer("C113735592").id()).isEqualTo("C1137355923");
  }

  @ParameterizedTest
  @CsvSource({
    "E1137355AZ7, falsche Prüfziffer",
    "D1137355AZ9, mit E beginnen",
    "E1137355aZ9, mit E beginnen",
    "E1137355AZ, mit E beginnen",
    "E1137355AZ99, mit E beginnen"
  })
  void ungueltigeNeloId(String id, String meldung) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new NeloId(id))
        .withMessageContaining(meldung);
  }

  @ParameterizedTest
  @ValueSource(strings = {"D1137355921", "C1137355922", "D113735592X"})
  void ungueltigeTrId(String id) {
    assertThatIllegalArgumentException().isThrownBy(() -> new TrId(id));
  }

  @ParameterizedTest
  @ValueSource(strings = {"C1137355924", "D1137355923", "C11373559233"})
  void ungueltigeSrId(String id) {
    assertThatIllegalArgumentException().isThrownBy(() -> new SrId(id));
  }
}
