package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Elementformat.Zeichenart;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ElementformatTest {

  @ParameterizedTest
  @CsvSource({
    "an..35, ALPHANUMERISCH, 1, 35",
    "n5, NUMERISCH, 5, 5",
    "n..15, NUMERISCH, 1, 15",
    "a3, ALPHA, 3, 3",
  })
  void schreibweiseDerMig(String schreibweise, Zeichenart art, int mindestens, int hoechstens) {
    assertThat(Elementformat.aus(schreibweise))
        .isEqualTo(new Elementformat(art, mindestens, hoechstens));
  }

  @ParameterizedTest
  @ValueSource(strings = {"x5", "an..", "n0", "an35x", "AN..35"})
  void unbekannteSchreibweise(String schreibweise) {
    assertThatIllegalArgumentException().isThrownBy(() -> Elementformat.aus(schreibweise));
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "-",
      value = {
        "n..3, 123, -",
        "n..3, -12.5, -",
        "n..3, '12,5', -",
        "n..3, 1234, ZU_LANG",
        "n..3, 1.2.3, ZEICHENART_FALSCH",
        "n..3, .5, ZEICHENART_FALSCH",
        "n3, 12, ZU_KURZ",
        "a3, AB1, ZEICHENART_FALSCH",
        "a3, ABC, -",
        "an..3, A1?, -",
        "an..3, ABCD, ZU_LANG",
      })
  void wertGegenFormat(String schreibweise, String wert, Strukturfehler erwartet) {
    assertThat(Elementformat.aus(schreibweise).pruefe(wert))
        .isEqualTo(Optional.ofNullable(erwartet));
  }
}
