package de.dmnsoftware.edifact.syntax;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TrennzeichenTest {

  @Test
  void standardBrauchtKeinUna() {
    assertThat(Trennzeichen.STANDARD.unaVorhanden()).isFalse();
    assertThat(Trennzeichen.STANDARD.alsUna()).isEqualTo("UNA:+.? '");
  }

  @Test
  void unaUebernimmtAlleSechsZeichen() {
    var t = Trennzeichen.ausUna("*#,! ~");

    assertThat(t)
        .isEqualTo(new Trennzeichen('*', '#', ',', '!', ' ', '~', true))
        .extracting(Trennzeichen::alsUna)
        .isEqualTo("UNA*#,! ~");
  }

  @Test
  void standardzeichenMitUnaBleibenErhalten() {
    assertThat(Trennzeichen.STANDARD.mitUna())
        .isEqualTo(Trennzeichen.ausUna(":+.? '"))
        .extracting(Trennzeichen::unaVorhanden)
        .isEqualTo(true);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "::.? '",
        "a+.? '",
        ":+.?1'",
        ":+.? \n",
        ":+;? '",
        ": .?+'",
        ":+.?\u0085'",
        ":+.?"
      })
  void ungueltigeUnaZeichenWerdenAbgelehnt(String una) {
    assertThatIllegalArgumentException().isThrownBy(() -> Trennzeichen.ausUna(una));
  }

  @ParameterizedTest
  @ValueSource(strings = {"*+.? '", ":*.? '", ":+,? '", ":+.* '", ":+.?*'", ":+.? *"})
  void abweichendeZeichenOhneUnaSindNichtMoeglich(String sechs) {
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Trennzeichen(
                sechs.charAt(0),
                sechs.charAt(1),
                sechs.charAt(2),
                sechs.charAt(3),
                sechs.charAt(4),
                sechs.charAt(5),
                false))
        .withMessage("Abweichende Trennzeichen brauchen ein UNA-Segment");
  }

  @Test
  void zeichenAusserhalbVonLatin1SindKeineTrennzeichen() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Trennzeichen('€', '+', '.', '?', ' ', '\'', true));
  }
}
