package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WahrheitTest {

  @ParameterizedTest
  @CsvSource({
    "WAHR, WAHR, WAHR, WAHR",
    "WAHR, FALSCH, FALSCH, WAHR",
    "WAHR, UNBEKANNT, UNBEKANNT, WAHR",
    "FALSCH, FALSCH, FALSCH, FALSCH",
    "FALSCH, UNBEKANNT, FALSCH, UNBEKANNT",
    "UNBEKANNT, UNBEKANNT, UNBEKANNT, UNBEKANNT",
  })
  void kleeneTafelnFuerUndUndOder(Wahrheit links, Wahrheit rechts, Wahrheit und, Wahrheit oder) {
    assertThat(links.und(rechts)).isEqualTo(und);
    assertThat(rechts.und(links)).isEqualTo(und);
    assertThat(links.oder(rechts)).isEqualTo(oder);
    assertThat(rechts.oder(links)).isEqualTo(oder);
  }

  @ParameterizedTest
  @CsvSource({"WAHR, FALSCH", "FALSCH, WAHR", "UNBEKANNT, UNBEKANNT"})
  void nicht(Wahrheit wert, Wahrheit erwartet) {
    assertThat(wert.nicht()).isEqualTo(erwartet);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "''                               | FALSCH",
        "FALSCH                           | FALSCH",
        "WAHR                             | WAHR",
        "FALSCH, FALSCH, FALSCH           | FALSCH",
        "WAHR, FALSCH, FALSCH             | WAHR",
        "WAHR, WAHR, FALSCH               | FALSCH",
        "WAHR, WAHR, WAHR                 | FALSCH",
        "UNBEKANNT                        | UNBEKANNT",
        "WAHR, UNBEKANNT, FALSCH          | UNBEKANNT",
        "FALSCH, UNBEKANNT, FALSCH        | UNBEKANNT",
        "WAHR, WAHR, UNBEKANNT            | FALSCH",
        "UNBEKANNT, UNBEKANNT, UNBEKANNT  | UNBEKANNT",
      })
  void genauEinesMitNullBisDreiWahren(String werte, Wahrheit erwartet) {
    List<Wahrheit> liste =
        werte.isBlank()
            ? List.of()
            : Arrays.stream(werte.split(",")).map(String::trim).map(Wahrheit::valueOf).toList();

    assertThat(Wahrheit.genauEines(liste)).isEqualTo(erwartet);
  }

  @ParameterizedTest
  @CsvSource({"true, WAHR", "false, FALSCH"})
  void ausBoolean(boolean wert, Wahrheit erwartet) {
    assertThat(Wahrheit.von(wert)).isEqualTo(erwartet);
  }
}
