package de.dmnsoftware.edifact.syntax;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class SyntaxfehlercodeTest {

  private static final Map<Ebene, Set<Integer>> ERLAUBT_LAUT_CONTRL_MIG =
      Map.of(
          Ebene.UCI, Set.of(2, 7, 12, 13, 16, 20, 21, 23, 25, 26, 28, 29, 32),
          Ebene.UCM, Set.of(12, 13, 16, 21, 22, 26, 28, 29, 39),
          Ebene.UCS, Set.of(13, 15, 16, 22, 35, 36),
          Ebene.UCD, Set.of(12, 13, 16, 19, 21, 22, 37, 38, 39, 40));

  @ParameterizedTest
  @EnumSource(Grund.class)
  void jederGrundHatJeEbeneEinenErlaubtenCode(Grund grund) {
    for (var ebene : Ebene.values()) {
      assertThat(ERLAUBT_LAUT_CONTRL_MIG.get(ebene))
          .as("%s auf %s", grund, ebene)
          .contains(Syntaxfehlercode.fuer(grund, ebene));
    }
  }

  @ParameterizedTest
  @CsvSource({
    "EMPFAENGER_FALSCH, UCI, 7",
    "DUBLETTE, UCI, 26",
    "DUBLETTE, UCM, 26",
    "ZEICHENSATZ_NICHT_UNTERSTUETZT, UCI, 2",
    "KEINE_NACHRICHT, UCI, 32",
    "PFLICHTANGABE_FEHLT, UCS, 13",
    "WERT_UNGUELTIG, UCD, 12",
    "WERT_UNGUELTIG, UCM, 12",
    "UNERWARTETES_SEGMENT, UCS, 15",
    "DEZIMALZEICHEN_FALSCH, UCD, 19",
    "SEGMENT_ZU_LANG, UCD, 39",
    "NACHRICHT_ZU_GROSS, UCS, 35",
    "FREIGABE_UNGUELTIG, UCI, 21",
    "UNA_UNGUELTIG, UCI, 20",
    "ZAEHLER_FALSCH, UCM, 29",
    "REFERENZ_FALSCH, UCI, 28"
  })
  void codeJeEbene(Grund grund, Ebene ebene, int code) {
    assertThat(Syntaxfehlercode.fuer(grund, ebene)).isEqualTo(code);
  }
}
