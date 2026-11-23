package de.dmnsoftware.edifact.kennung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MaloIdTest {

  @Test
  void beispielAusDerAnwendungshilfeIstGueltig() {
    assertThat(new MaloId("41373559241").id()).isEqualTo("41373559241");
    assertThat(Pruefziffernverfahren.LOK_WAGGON.pruefziffer("4137355924")).isEqualTo(1);
  }

  @Test
  void aenderungUmFuenfAufGeraderStelleBleibtUnerkannt() {
    assertThatNoException().isThrownBy(() -> new MaloId("46373559241"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"51373559241", "42373559241", "41473559241", "41383559241", "41373559240"})
  void geaenderteZifferFaelltAuf(String id) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MaloId(id))
        .withMessageContaining("Prüfziffer");
  }

  @ParameterizedTest
  @ValueSource(strings = {"01373559241", "4137355924", "413735592411", "4137355924a", ""})
  void formatWirdGeprueft(String id) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MaloId(id))
        .withMessageContaining("11 Ziffern");
  }

  @Test
  void meldungNenntDieIdNicht() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MaloId("51234567894"))
        .withMessage("MaLo-ID hat eine falsche Prüfziffer");
  }

  @Test
  void pruefzifferZehnWirdNull() {
    assertThat(MaloId.mitPruefziffer("1000000000").id()).isEqualTo("10000000009");
    assertThat(MaloId.mitPruefziffer("5500000000").id()).isEqualTo("55000000005");
    assertThat(MaloId.mitPruefziffer("1900000000").id()).isEqualTo("19000000001");
    assertThat(MaloId.mitPruefziffer("2400000000").id()).isEqualTo("24000000000");
  }
}
