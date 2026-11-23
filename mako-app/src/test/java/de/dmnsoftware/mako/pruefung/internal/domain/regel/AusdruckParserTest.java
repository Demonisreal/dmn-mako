package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.b;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.folge;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.genauEines;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.oder;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.und;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AusdruckParserTest {

  @Test
  void einzelneBedingung() {
    assertThat(AusdruckParser.lies("[355]")).isEqualTo(b(355));
  }

  @Test
  void zeitbausteinUndPaketmerkmal() {
    assertThat(AusdruckParser.lies("[UB1]")).isEqualTo(new Zeitbaustein(1));
    assertThat(AusdruckParser.lies("[13P1..1]")).isEqualTo(new Paketmerkmal(13, 1, 1));
    assertThat(AusdruckParser.lies("[1P0..n]"))
        .isEqualTo(new Paketmerkmal(1, 0, Paketmerkmal.UNBEGRENZT));
  }

  @Test
  void nebeneinanderBindetStaerkerAlsUnd() {
    assertThat(AusdruckParser.lies("[914] ∧ [937] [41]"))
        .isEqualTo(und(b(914), folge(b(937), b(41))));
  }

  @Test
  void klammernBleibenAlsTeilbaumErhalten() {
    assertThat(AusdruckParser.lies("[2061] ∧ ([476] ⊻ [478])"))
        .isEqualTo(und(b(2061), genauEines(b(476), b(478))));
  }

  @Test
  void ausdruckAusDerMsconsZeile9244() {
    var text =
        "([951] (([510] ∧ [35]) ∨ ([535] ∧ ([32] ∧ ([36] ∨ [80]))))) ⊻ ([960] [575] ∧ [35] ∧"
            + " ([36] ∨ [33]))";

    assertThat(AusdruckParser.lies(text))
        .isEqualTo(
            genauEines(
                folge(
                    b(951), oder(und(b(510), b(35)), und(b(535), und(b(32), oder(b(36), b(80)))))),
                und(folge(b(960), b(575)), b(35), oder(b(36), b(33)))));
  }

  @Test
  void klammerUmEinenBezugIstNurDerBezug() {
    assertThat(AusdruckParser.lies("(([7]))")).isEqualTo(b(7));
  }

  @Test
  void leerzeichenSindEgal() {
    assertThat(AusdruckParser.lies("  [1]∧[2]   [3] ")).isEqualTo(und(b(1), folge(b(2), b(3))));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "[1] ∧ [2] ∨ [3]        | Verschiedene Operatoren ohne Klammern an Stelle 11",
        "[1] ⊻ [2] ∧ [3]        | Verschiedene Operatoren ohne Klammern an Stelle 11",
        "''                     | Leerer Ausdruck",
        "'   '                  | Leerer Ausdruck",
        "[1] ∧                  | Ausdruck endet unerwartet an Stelle 6",
        "([1] ∧ [2]             | Schließende Klammer fehlt an Stelle 11",
        "[1] ∧ [2])             | Unerwartetes Zeichen ')' an Stelle 10",
        "[12                    | Schließende eckige Klammer fehlt an Stelle 1",
        "[A1]                   | Unbekannter Bezug [A1] an Stelle 1",
        "[0]                    | Unbekannter Bezug [0] an Stelle 1",
        "[UB0]                  | Unbekannter Bezug [UB0] an Stelle 1",
        "[1P2..1]               | Paketmerkmal [1P2..1] mit n > m an Stelle 1",
        "¬[1]                   | Erwartet '[' oder '(' an Stelle 1",
        "[1] ∧ ∧ [2]            | Erwartet '[' oder '(' an Stelle 7",
      })
  void fehlerNennenGrundUndStelle(String text, String meldung) {
    assertThatThrownBy(() -> AusdruckParser.lies(text))
        .isInstanceOf(Ausdrucksfehler.class)
        .hasMessage(meldung);
  }

  @Test
  void zuTiefeKlammernWerdenAbgelehnt() {
    var text = "(".repeat(33) + "[1]" + ")".repeat(33);

    assertThatThrownBy(() -> AusdruckParser.lies(text))
        .isInstanceOf(Ausdrucksfehler.class)
        .hasMessageStartingWith("Klammern zu tief verschachtelt");
  }

  @Test
  void zweiunddreissigKlammernGehenNoch() {
    assertThat(AusdruckParser.lies("(".repeat(32) + "[1]" + ")".repeat(32))).isEqualTo(b(1));
  }

  @Test
  void textformSetztKlammernNurWoNoetig() {
    var ausdruck = AusdruckParser.lies("[1] [2] ∧ ([3] ⊻ [4P0..n]) ∧ (([5] [6]) [UB1])");

    assertThat(ausdruck.alsText()).isEqualTo("[1] [2] ∧ ([3] ⊻ [4P0..n]) ∧ ([5] [6]) [UB1]");
  }
}
