package de.dmnsoftware.edifact.syntax;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class EdifactSyntaxFehlerTest {

  private static final Map<Ebene, Set<Integer>> ERLAUBT_LAUT_CONTRL_MIG =
      Map.of(
          Ebene.UCI, Set.of(2, 7, 12, 13, 16, 20, 21, 23, 25, 26, 28, 29, 32),
          Ebene.UCM, Set.of(12, 13, 16, 21, 22, 26, 28, 29, 39),
          Ebene.UCS, Set.of(13, 15, 16, 22, 35, 36),
          Ebene.UCD, Set.of(12, 13, 16, 19, 21, 22, 37, 38, 39, 40));

  private static final GelesenesSegment LOC =
      new GelesenesSegment(
          new Segment(
              "LOC",
              Datenelement.of("Z16"),
              Datenelement.of("51234567895"),
              Datenelement.of("x".repeat(60))),
          new Fundstelle(7, 300));

  @ParameterizedTest
  @EnumSource(Grund.class)
  void jederGrundHatJeEbeneEinenErlaubtenCode(Grund grund) {
    for (var ebene : Ebene.values()) {
      assertThat(ERLAUBT_LAUT_CONTRL_MIG.get(ebene))
          .as("%s auf %s", grund, ebene)
          .contains(grund.contrlCode(ebene));
    }
  }

  @Test
  void ebeneFolgtAusDemOrtDesFehlers() {
    var unb = fehler(new Segment("UNB", Datenelement.of("UNOC", "4")), 2);
    var unt = fehler(new Segment("UNT", Datenelement.of("3"), Datenelement.of("1")), 2);
    var fehlendesNachUnh = fehler(new Segment("UNH", Datenelement.of("1")), 0);
    var segment = fehler(new Segment("XYZ"), 1);
    var element = fehler(new Segment("QTY", Datenelement.of("220", "x")), 2);

    assertThat(unb.ebene()).isEqualTo(Ebene.UCI);
    assertThat(imUnh(unt).ebene()).isEqualTo(Ebene.UCM);
    assertThat(imUnh(fehlendesNachUnh).ebene()).isEqualTo(Ebene.UCS);
    assertThat(imUnh(segment).ebene()).isEqualTo(Ebene.UCS);
    assertThat(imUnh(element).ebene()).isEqualTo(Ebene.UCD);
    assertThat(imUnh(element).contrlCode()).isEqualTo(12);
    assertThat(imUnh(segment).contrlCode()).isEqualTo(15);
  }

  @ParameterizedTest
  @CsvSource({
    "DATEI_ZU_GROSS, QTY, 2, UCI",
    "ZU_VIELE_NACHRICHTEN, UNH, 1, UCI",
    "UNT_FEHLT, UNZ, 1, UCM",
    "UNT_FEHLT, BGM, 2, UCM",
    "ZU_VIELE_ELEMENTE, QTY, 5, UCS",
    "UNERWARTETES_SEGMENT, BGM, 1, UCS",
    "NACHRICHT_ZU_GROSS, QTY, 1, UCS",
    "ZU_VIELE_KOMPONENTEN, QTY, 2, UCD",
    "WERT_UNGUELTIG, UNT, 2, UCM",
    "PFLICHTANGABE_FEHLT, UNH, 0, UCS"
  })
  void ebeneJeGrundInDerNachricht(Grund grund, String tag, int elementposition, Ebene ebene) {
    var fehler =
        new EdifactSyntaxFehler(
                grund,
                "",
                new GelesenesSegment(new Segment(tag), new Fundstelle(4, 50)),
                Trennzeichen.STANDARD,
                elementposition,
                1)
            .inNachricht("1", Datenelement.of("UTILMD"), 3);

    assertThat(fehler.ebene()).isEqualTo(ebene);
  }

  @Test
  void ungueltigerTagUndQualifierFehlenInDerMeldung() {
    var fehler =
        new EdifactSyntaxFehler(
            Grund.WERT_UNGUELTIG, "", new Fundstelle(2, 9), "ab\n", "Z16", 2, 1, "");
    var mitName =
        new EdifactSyntaxFehler(
            Grund.WERT_UNGUELTIG,
            "",
            new GelesenesSegment(
                new Segment("NAD", Datenelement.of("Mustermann Erika")), new Fundstelle(2, 9)),
            Trennzeichen.STANDARD,
            2,
            1);

    assertThat(fehler.getMessage())
        .isEqualTo("Segment 2, Byte 9, Element 2, Komponente 1: Ungültiger Wert");
    assertThat(fehler.tag()).isEmpty();
    assertThat(mitName.getMessage())
        .isEqualTo("Segment 2, Byte 9, NAD, Element 2, Komponente 1: Ungültiger Wert");
  }

  @Test
  void auszugLiegtUmDasFehlerhafteElement() {
    var fehler =
        new EdifactSyntaxFehler(Grund.WERT_UNGUELTIG, "", LOC, Trennzeichen.STANDARD, 3, 1);

    assertThat(fehler.auszug()).isEqualTo("LOC+Z16+51234567895+" + "x".repeat(20));
  }

  @Test
  void meldungUndDetailSindBegrenztUndEscapt() {
    var fehler =
        new EdifactSyntaxFehler(
            Grund.WERT_UNGUELTIG,
            " " + "d".repeat(500),
            new GelesenesSegment(
                new Segment("RFF", Datenelement.of("Z13‮" + "q".repeat(100))),
                new Fundstelle(3, 40)),
            Trennzeichen.STANDARD,
            2,
            2);

    assertThat(fehler.getMessage())
        .isEqualTo("Segment 3, Byte 40, RFF, Element 2, Komponente 2: Ungültiger Wert");
    assertThat(fehler.detail()).startsWith("\\u2028ddd").hasSize(120);
    assertThat(fehler.auszug()).startsWith("RFF+Z13\\u202E").hasSize(40);
  }

  @Test
  void kontextBleibtBeimErweiternErhalten() {
    var unb = new Segment("UNB", Datenelement.of("UNOC", "3"));
    var s009 = Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2");

    var fehler = fehler(new Segment("BGM"), 1).inNachricht("7", s009, 2).mitUnb(unb);

    assertThat(fehler.unb()).contains(unb);
    assertThat(fehler.nachrichtenreferenz()).contains("7");
    assertThat(fehler.nachrichtenkennung()).contains(s009);
    assertThat(fehler.segmentposition()).isEqualTo(2);
    assertThat(fehler.tag()).isEqualTo("BGM");
  }

  private static EdifactSyntaxFehler fehler(Segment segment, int elementposition) {
    return new EdifactSyntaxFehler(
        Grund.WERT_UNGUELTIG,
        "",
        new GelesenesSegment(segment, new Fundstelle(1, 0)),
        Trennzeichen.STANDARD,
        elementposition,
        elementposition > 1 ? 1 : 0);
  }

  private static EdifactSyntaxFehler imUnh(EdifactSyntaxFehler fehler) {
    return fehler.inNachricht("1", Datenelement.of("UTILMD"), 2);
  }
}
