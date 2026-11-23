package de.dmnsoftware.edifact.nachricht;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class UtilmdLieferantenwechselTest {

  private static final String KOPF =
      "BGM+E01+DOK1'DTM+137:202611230815?+00:303'"
          + "NAD+MS+9910000000010::293'NAD+MR+9920000000027::293'";
  private static final String ANMELDUNG =
      KOPF
          + "IDE+24+V1'DTM+92:202612312300?+00:303'STS+7++E03+ZW4'"
          + "LOC+Z16+51234567895'RFF+Z13:55001'"
          + "SEQ+Z79+1'PIA+5+9991000002082:Z11'CCI+Z66'CAV+ZV4:::11XMUSTERBKV-1'"
          + "SEQ+ZH0+1'CCI+Z65+++Z01'"
          + "SEQ+Z01'CCI+++Z15'"
          + "SEQ+Z75'CCI+Z61++ZF9'CAV+ZU6'"
          + "NAD+Z09+++Beispiel:Erika:::Dr.:Z01'"
          + "NAD+Z04+++Beispiel:Erika:::Dr.:Z01+Musterweg::12a:Nord+Musterstadt++01234+DE'";

  private final UtilmdLeser leser = new UtilmdLeser(Trennzeichen.STANDARD);
  private final UtilmdSchreiber schreiber = new UtilmdSchreiber();

  @Test
  void anmeldungMitProduktpaketUndKunde() {
    var vorgang = leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, ANMELDUNG)).vorgaenge().getFirst();

    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("E03", Optional.of("ZW4")));
    assertThat(vorgang.sequenzen())
        .containsExactly(
            new Utilmd.Sequenz(
                "Z79",
                Optional.of("1"),
                Optional.of(new Utilmd.Produkt("9991000002082", "Z11")),
                List.of(
                    new Utilmd.Merkmal(
                        Optional.of("Z66"),
                        Optional.empty(),
                        Optional.empty(),
                        List.of(
                            new Utilmd.Merkmalswert(
                                "ZV4", Optional.empty(), Optional.of("11XMUSTERBKV-1")))))),
            new Utilmd.Sequenz(
                "ZH0",
                Optional.of("1"),
                Optional.empty(),
                List.of(
                    new Utilmd.Merkmal(
                        Optional.of("Z65"), Optional.empty(), Optional.of("Z01"), List.of()))),
            new Utilmd.Sequenz(
                "Z01",
                Optional.empty(),
                Optional.empty(),
                List.of(
                    new Utilmd.Merkmal(
                        Optional.empty(), Optional.of("Z15"), Optional.empty(), List.of()))),
            new Utilmd.Sequenz(
                "Z75",
                Optional.empty(),
                Optional.empty(),
                List.of(
                    new Utilmd.Merkmal(
                        Optional.of("Z61"),
                        Optional.of("ZF9"),
                        Optional.empty(),
                        List.of(
                            new Utilmd.Merkmalswert("ZU6", Optional.empty(), Optional.empty()))))));
    var name = new Utilmd.Name(List.of("Beispiel", "Erika", "", "", "Dr."), "Z01");
    assertThat(vorgang.beteiligte())
        .containsExactly(
            new Utilmd.Beteiligter.Kunde("Z09", name, Optional.empty()),
            new Utilmd.Beteiligter.Kunde(
                "Z04",
                name,
                Optional.of(
                    new Utilmd.Anschrift(
                        List.of("Musterweg", "", "12a", "Nord"),
                        "Musterstadt",
                        Optional.of("01234"),
                        "DE"))));
  }

  @Test
  void anmeldungWirdSegmentgenauZurueckgeschrieben() {
    var utilmd = leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, ANMELDUNG));

    assertThat(
            schreiber.schreiben(utilmd).stream()
                .map(segment -> segment.alsText(Trennzeichen.STANDARD))
                .reduce("", String::concat))
        .isEqualTo(ANMELDUNG);
  }

  @Test
  void ablehnungMitAndererAnmeldungUndWiderspruch() {
    var vorgang =
        leser
            .lesen(
                Rohlinge.aus(
                    Rohlinge.UTILMD,
                    KOPF
                        + "IDE+24+A1'DTM+Z07:202612312300?+00:303'DTM+Z08:202612021000?+00:303'"
                        + "STS+7++E03+ZW4'STS+E01++A50:E_0623'STS+Z35++A35:E_0624'"
                        + "RFF+Z13:55003'RFF+TN:V1'NAD+VY+9920000000027::293'"))
            .vorgaenge()
            .getFirst();

    assertThat(vorgang.lieferbeginnInBearbeitung()).contains(Instant.parse("2026-12-31T23:00:00Z"));
    assertThat(vorgang.naechsteBearbeitung()).contains(Instant.parse("2026-12-02T10:00:00Z"));
    assertThat(vorgang.antwortDesDritten()).contains(new Utilmd.Antwortstatus("A35", "E_0624"));
    assertThat(vorgang.beteiligte())
        .containsExactly(new Utilmd.Beteiligter.Marktpartner("VY", UtilmdTest.NETZBETREIBER));
  }

  @Test
  void beendigungsanfrageMitUebertragungstag() {
    var text =
        KOPF.replace("E01+DOK1", "E02+DOK3")
            + "IDE+24+B1'DTM+93:202612312300?+00:303'DTM+154:20261123:102'"
            + "STS+7++E01+ZW4'LOC+Z16+51234567895'RFF+Z13:55010'"
            + "NAD+Z09+++Beispiel GmbH:Werk Nord::::Z02'NAD+VY+9910000000010::293'";

    var utilmd = leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, text));
    var vorgang = utilmd.vorgaenge().getFirst();

    assertThat(vorgang.uebertragungstagAnmeldung()).contains(LocalDate.of(2026, 11, 23));
    assertThat(vorgang.beteiligte())
        .containsExactly(
            new Utilmd.Beteiligter.Kunde(
                "Z09",
                new Utilmd.Name(List.of("Beispiel GmbH", "Werk Nord"), "Z02"),
                Optional.empty()),
            new Utilmd.Beteiligter.Marktpartner("VY", UtilmdTest.LIEFERANT));
    assertThat(
            schreiber.schreiben(utilmd).stream()
                .map(segment -> segment.alsText(Trennzeichen.STANDARD))
                .reduce("", String::concat))
        .isEqualTo(text);
  }

  @Test
  void unbekannteBestandteileWerdenUebergangen() {
    var vorgang =
        leser
            .lesen(
                Rohlinge.aus(
                    Rohlinge.UTILMD,
                    KOPF
                        + "IDE+24+V1'RFF+Z13:55002'SEQ+ZF3'CAV+Z91:9920000000027::Z39'"
                        + "RFF+Z19:DE0099200000271234500000000000042'CCI+++ZB3'"
                        + "CAV+Z91:9920000000027::Z39'QTY+11:50:P1'NAD+Z03++Zusatz'"))
            .vorgaenge()
            .getFirst();

    assertThat(vorgang.sequenzen())
        .containsExactly(
            new Utilmd.Sequenz(
                "ZF3",
                Optional.empty(),
                Optional.empty(),
                List.of(
                    new Utilmd.Merkmal(
                        Optional.empty(),
                        Optional.of("ZB3"),
                        Optional.empty(),
                        List.of(
                            new Utilmd.Merkmalswert(
                                "Z91", Optional.of("9920000000027"), Optional.of("Z39")))))));
    assertThat(vorgang.beteiligte()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "DTM+154:202611231000?+00:303'            | WERT_UNGUELTIG      | 8 | 2 | 3",
        "DTM+154:2026112:102'                     | WERT_UNGUELTIG      | 8 | 2 | 2",
        "DTM+154:20261131:102'                    | WERT_UNGUELTIG      | 8 | 2 | 2",
        "SEQ+Z79+1'CCI++X'                        | PFLICHTANGABE_FEHLT | 9 | 2 | 1",
        "NAD+Z09+++Beispiel'                      | PFLICHTANGABE_FEHLT | 8 | 5 | 6",
        "NAD+Z09+++:Erika::::Z01'                 | PFLICHTANGABE_FEHLT | 8 | 5 | 1",
        "NAD+Z09+++a:b:c:d:e:Z01:x'               | WERT_UNGUELTIG      | 8 | 5 | 7",
        "NAD+Z04+++a:::::Z01+a:b:c:d:e+Ort++1+DE' | WERT_UNGUELTIG      | 8 | 6 | 5",
        "NAD+Z04+++a:::::Z01+:b+Ort++1+DE'        | PFLICHTANGABE_FEHLT | 8 | 6 | 1",
        "NAD+Z04+++a:::::Z01+Weg++++DE'           | PFLICHTANGABE_FEHLT | 8 | 7 | 1",
        "NAD+VY+9920000000028::293'               | WERT_UNGUELTIG      | 8 | 3 | 1",
        "STS+Z35++A35'                            | PFLICHTANGABE_FEHLT | 8 | 4 | 2"
      })
  void fehlerhafteAngaben(String segment, Grund grund, int position, int element, int komponente) {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                leser.lesen(
                    Rohlinge.aus(
                        Rohlinge.UTILMD, KOPF + "IDE+24+V1'RFF+Z13:55001'" + segment.strip())));

    assertThat(fehler).isNotNull();
    assertThat(fehler)
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @Test
  void datumAusserhalbVonVierStellenLaesstSichNichtSchreiben() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Segmentbau().dtm("154", LocalDate.of(10000, 1, 1)));
    assertThat(new Segmentbau().dtm("154", LocalDate.of(2027, 1, 4)).segmente())
        .extracting(segment -> segment.alsText(Trennzeichen.STANDARD))
        .containsExactly("DTM+154:20270104:102'");
  }

  static Stream<Arguments> modellregeln() {
    return Stream.of(
        regel(
            "Transaktionsgrund ohne Code",
            () -> new Utilmd.Transaktionsgrund("", Optional.empty())),
        regel(
            "Transaktionsgrund mit leerer Ergänzung",
            () -> new Utilmd.Transaktionsgrund("E03", Optional.of(""))),
        regel(
            "SEQ ohne Handlung",
            () -> new Utilmd.Sequenz("", Optional.empty(), Optional.empty(), List.of())),
        regel(
            "SEQ mit leerer Folgenummer",
            () -> new Utilmd.Sequenz("Z79", Optional.of(""), Optional.empty(), List.of())),
        regel("Produkt ohne Code", () -> new Utilmd.Produkt("", "Z11")),
        regel("Produkt ohne Art", () -> new Utilmd.Produkt("9991000002082", "")),
        regel(
            "CCI ohne Klasse und Merkmal",
            () ->
                new Utilmd.Merkmal(
                    Optional.empty(), Optional.empty(), Optional.of("Z01"), List.of())),
        regel(
            "CCI mit leerer Ausprägung",
            () ->
                new Utilmd.Merkmal(
                    Optional.of("Z65"), Optional.empty(), Optional.of(""), List.of())),
        regel(
            "CAV ohne Code", () -> new Utilmd.Merkmalswert("", Optional.empty(), Optional.empty())),
        regel(
            "CAV mit leerer Codeliste",
            () -> new Utilmd.Merkmalswert("Z91", Optional.of(""), Optional.empty())),
        regel(
            "CAV mit leerem Wert",
            () -> new Utilmd.Merkmalswert("ZV4", Optional.empty(), Optional.of(""))),
        regel(
            "Marktpartner ohne Rolle",
            () -> new Utilmd.Beteiligter.Marktpartner("", UtilmdTest.LIEFERANT)),
        regel(
            "Kunde ohne Rolle",
            () ->
                new Utilmd.Beteiligter.Kunde(
                    "", new Utilmd.Name(List.of("Beispiel"), "Z01"), Optional.empty())),
        regel("Name ohne Teile", () -> new Utilmd.Name(List.of("", ""), "Z01")),
        regel("Name ohne Struktur", () -> new Utilmd.Name(List.of("Beispiel"), "")),
        regel(
            "Name mit sechs Teilen",
            () -> new Utilmd.Name(List.of("a", "b", "c", "d", "e", "f"), "Z01")),
        regel("Name mit leerem ersten Teil", () -> new Utilmd.Name(List.of("", "Erika"), "Z01")),
        regel(
            "Anschrift ohne Straße",
            () -> new Utilmd.Anschrift(List.of(), "Ort", Optional.empty(), "DE")),
        regel(
            "Anschrift mit fünf Straßenteilen",
            () ->
                new Utilmd.Anschrift(
                    List.of("a", "b", "c", "d", "e"), "Ort", Optional.empty(), "DE")),
        regel(
            "Anschrift ohne Ort",
            () -> new Utilmd.Anschrift(List.of("Weg"), "", Optional.empty(), "DE")),
        regel(
            "Anschrift ohne Land",
            () -> new Utilmd.Anschrift(List.of("Weg"), "Ort", Optional.empty(), "")),
        regel(
            "Anschrift mit leerer Postleitzahl",
            () -> new Utilmd.Anschrift(List.of("Weg"), "Ort", Optional.of(""), "DE")));
  }

  @ParameterizedTest
  @MethodSource("modellregeln")
  void modellregelnGreifen(ThrowingCallable erzeugung) {
    assertThatIllegalArgumentException().isThrownBy(erzeugung);
  }

  @Test
  void leereEndenBeiNameUndStrasseFallenWeg() {
    assertThat(new Utilmd.Name(List.of("Beispiel", "", ""), "Z01").teile())
        .containsExactly("Beispiel");
    assertThat(
            new Utilmd.Anschrift(List.of("Weg", "", "3", ""), "Ort", Optional.empty(), "DE")
                .strasse())
        .containsExactly("Weg", "", "3");
  }

  private static Arguments regel(String name, ThrowingCallable erzeugung) {
    return Arguments.of(Named.of(name, erzeugung));
  }
}
