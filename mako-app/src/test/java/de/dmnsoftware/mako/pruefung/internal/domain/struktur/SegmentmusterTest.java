package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SegmentmusterTest {

  private static final Segment STS =
      new Segment(
          "STS",
          Datenelement.of("7"),
          Datenelement.LEER,
          Datenelement.of("E03", "E_0623"),
          Datenelement.of("ZW0"));

  @ParameterizedTest
  @CsvSource({
    "STS, true",
    "STS+7, true",
    "STS+7++E03+ZW0, true",
    "STS+7++xxx+ZW0, true",
    "STS+7++E01/E03+ZW2/ZW0, true",
    "STS+7++:E_0623, true",
    "STS+7++:E_0624, false",
    "STS+7++xxx+ZW1, false",
    "STS+E01, false",
    "STS+7+++ZW0+X, false",
    "DTM+7, false",
  })
  void musterInAhbSchreibweise(String muster, boolean passt) {
    assertThat(Segmentmuster.aus(muster).passt(STS)).isEqualTo(passt);
  }

  @ParameterizedTest
  @CsvSource({"sts+7", "S+7", "''"})
  void kennungMussEinTagSein(String muster) {
    assertThatIllegalArgumentException().isThrownBy(() -> Segmentmuster.aus(muster));
  }
}
