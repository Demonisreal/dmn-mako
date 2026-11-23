package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WirkungTest {

  @ParameterizedTest
  @CsvSource({
    "1, VORAUSSETZUNG",
    "499, VORAUSSETZUNG",
    "500, HINWEIS",
    "899, HINWEIS",
    "900, ANFORDERUNG",
    "931, ANFORDERUNG",
    "2061, ANFORDERUNG",
  })
  void vorgabeNachNummernkreis(int nummer, Wirkung erwartet) {
    assertThat(Wirkung.nachNummernkreis(new BedingungsId(nummer))).isEqualTo(erwartet);
  }
}
