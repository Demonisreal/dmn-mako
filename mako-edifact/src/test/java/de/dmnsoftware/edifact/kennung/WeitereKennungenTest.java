package de.dmnsoftware.edifact.kennung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
}
