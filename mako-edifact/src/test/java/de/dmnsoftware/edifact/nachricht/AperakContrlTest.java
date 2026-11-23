package de.dmnsoftware.edifact.nachricht;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class AperakContrlTest {

  private static final String APERAK_KOPF =
      "BGM+313+AP1'DTM+137:202611230815?+00:303'RFF+ACE:REF7'DTM+171:202611230800?+00:303'"
          + "NAD+MS+9920000000027::293'NAD+MR+9910000000010::293'";

  @Test
  void liestAperakMitAnwendungsfehlern() {
    var aperak =
        new AperakLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.APERAK,
                    APERAK_KOPF
                        + "ERC+Z29'FTX+ABO+++Datum fehlt'RFF+ACW:7'RFF+AGO:DOK1'FTX+AAO+++x'RFF+TN:V1'"
                        + "FTX+Z02+++Beginn zum:DTM?+92?:20261001?:303'"
                        + "ERC+Z10'RFF+ACW:8'RFF+AGO:DOK2'"));

    assertThat(aperak)
        .isEqualTo(
            new Aperak(
                new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
                "313",
                "AP1",
                Instant.parse("2026-11-23T08:15:00Z"),
                "REF7",
                Instant.parse("2026-11-23T08:00:00Z"),
                Optional.empty(),
                Optional.empty(),
                UtilmdTest.NETZBETREIBER,
                UtilmdTest.LIEFERANT,
                List.of(
                    new Aperak.Anwendungsfehler(
                        "Z29",
                        List.of("Datum fehlt"),
                        "7",
                        "DOK1",
                        Optional.of("V1"),
                        List.of("Beginn zum", "DTM+92:20261001:303")),
                    new Aperak.Anwendungsfehler("Z10", "8", "DOK2", Optional.empty(), List.of()))));
  }

  @Test
  void aperakMitBezugImKopfLaesstSichSchreibenUndLesen() {
    var aperak =
        new Aperak(
            new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
            "312",
            "AP2",
            Instant.parse("2026-11-23T08:15:00Z"),
            "REF7",
            Instant.parse("2026-11-23T08:00:00Z"),
            Optional.of("DOK1"),
            Optional.of("V1"),
            UtilmdTest.NETZBETREIBER,
            UtilmdTest.LIEFERANT,
            List.of());

    var text =
        new AperakSchreiber()
            .schreiben(aperak).stream()
                .map(segment -> segment.alsText(Trennzeichen.STANDARD))
                .reduce("", String::concat);

    assertThat(text).contains("RFF+AGO:DOK1'RFF+TN:V1'NAD+MS");
    assertThat(new AperakLeser(Trennzeichen.STANDARD).lesen(Rohlinge.aus(Rohlinge.APERAK, text)))
        .isEqualTo(aperak);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "BGM+313+AP1'DTM+137:202611230815?+00:303'DTM+171:202611230800?+00:303' | PFLICHTANGABE_FEHLT | 4 | 0 | 0",
        "BGM+313+AP1'DTM+137:202611230815?+00:303'RFF+ACE:REF7' | PFLICHTANGABE_FEHLT | 4 | 0 | 0",
        "BGM+313+AP1'DTM+137:202611230815?+00:303'RFF+ACE:REF7'DTM+171:202611230800?+00:303' | PFLICHTANGABE_FEHLT | 5 | 0 | 0",
        "BGM+313+AP1'DTM+137:202611230815?+00:303'RFF+ACE:REF7'DTM+171:202611230800?+00:303'NAD+MS+9920000000027::293' | PFLICHTANGABE_FEHLT | 6 | 0 | 0",
        "BGM+313+AP1'DTM+735:202611230815?+00:303'RFF+ACE:REF7' | UNERWARTETES_SEGMENT | 3 | 1 | 1",
        "BGM+313+AP1'RFF+ACE:REF7' | UNERWARTETES_SEGMENT | 3 | 1 | 1",
        "BGM+313+AP1'DTM+137:202611310815?+00:303'RFF+ACE:REF7' | WERT_UNGUELTIG | 3 | 2 | 2",
        "BGM+313+AP1'DTM+137:202611230815?+00:303'RFF+ACE:REF7'DTM+171:202611230800:102' | WERT_UNGUELTIG | 5 | 2 | 3"
      })
  void aperakKopfUnvollstaendigOderFalsch(
      String segmente, Grund grund, int position, int element, int komponente) {
    assertThat(aperakFehler(segmente.strip()))
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @Test
  void fehlerortStehtVorOderNachDerVorgangsnummer() {
    var ohneVorgang =
        new Aperak.Anwendungsfehler(
            "Z29", "7", "DOK1", Optional.empty(), List.of("Nachrichtendatum"));
    var mitVorgang =
        new Aperak.Anwendungsfehler(
            "Z35", "7", "DOK1", Optional.of("V1"), List.of("Beginn zum", "DTM+92:x:303"));
    var aperak =
        new Aperak(
            new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
            "313",
            "AP3",
            Instant.parse("2026-11-23T08:15:00Z"),
            "REF7",
            Instant.parse("2026-11-23T08:00:00Z"),
            Optional.empty(),
            Optional.empty(),
            UtilmdTest.NETZBETREIBER,
            UtilmdTest.LIEFERANT,
            List.of(ohneVorgang, mitVorgang));

    var text =
        new AperakSchreiber()
            .schreiben(aperak).stream()
                .map(segment -> segment.alsText(Trennzeichen.STANDARD))
                .reduce("", String::concat);

    assertThat(text)
        .contains("ERC+Z29'RFF+ACW:7'RFF+AGO:DOK1'FTX+Z02+++Nachrichtendatum'ERC+Z35'")
        .endsWith("RFF+AGO:DOK1'RFF+TN:V1'FTX+Z02+++Beginn zum:DTM?+92?:x?:303'");
    assertThat(new AperakLeser(Trennzeichen.STANDARD).lesen(Rohlinge.aus(Rohlinge.APERAK, text)))
        .isEqualTo(aperak);
  }

  @Test
  void informationStehtDirektNachDemErc() {
    var zeitintervall =
        new Aperak.Anwendungsfehler(
            "Z34",
            List.of("DTM+163:202610010000+00:303", "DTM+164:202609302200+00:303"),
            "7",
            "DOK1",
            Optional.empty(),
            List.of());
    var aperak =
        new Aperak(
            new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
            "313",
            "AP3",
            Instant.parse("2026-11-23T08:15:00Z"),
            "REF7",
            Instant.parse("2026-11-23T08:00:00Z"),
            Optional.empty(),
            Optional.empty(),
            UtilmdTest.NETZBETREIBER,
            UtilmdTest.LIEFERANT,
            List.of(zeitintervall));

    var text =
        new AperakSchreiber()
            .schreiben(aperak).stream()
                .map(segment -> segment.alsText(Trennzeichen.STANDARD))
                .reduce("", String::concat);

    assertThat(text)
        .endsWith(
            "ERC+Z34'FTX+ABO+++DTM?+163?:202610010000?+00?:303:DTM?+164?:202609302200?+00?:303'"
                + "RFF+ACW:7'RFF+AGO:DOK1'");
    assertThat(new AperakLeser(Trennzeichen.STANDARD).lesen(Rohlinge.aus(Rohlinge.APERAK, text)))
        .isEqualTo(aperak);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "FTX+ABO' | PFLICHTANGABE_FEHLT | 5 | 1",
        "FTX+ABO+++:b' | PFLICHTANGABE_FEHLT | 5 | 1",
        "FTX+ABO+++a:b:c' | WERT_UNGUELTIG | 5 | 3"
      })
  void informationUnvollstaendig(String ftx, Grund grund, int element, int komponente) {
    assertThat(aperakFehler(APERAK_KOPF + "ERC+Z34'" + ftx.strip() + "RFF+ACW:7'RFF+AGO:DOK1'"))
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, 9, element, komponente);
  }

  @ParameterizedTest
  @CsvSource({"FTX+ABO, ERC+Z34'", "FTX+Z02, ERC+Z29'RFF+ACW:7'RFF+AGO:DOK1'"})
  void textteilMitHoechstens512Zeichen(String ftx, String davor) {
    var passt = "x".repeat(512);
    var zuLang = "x".repeat(513);
    var danach = ftx.equals("FTX+ABO") ? "RFF+ACW:7'RFF+AGO:DOK1'" : "";

    var aperak =
        new AperakLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.APERAK, APERAK_KOPF + davor + ftx + "+++a:" + passt + "'" + danach));
    var fehler = aperakFehler(APERAK_KOPF + davor + ftx + "+++a:" + zuLang + "'" + danach);

    var fehlerfall = aperak.anwendungsfehler().getFirst();
    assertThat(ftx.equals("FTX+ABO") ? fehlerfall.information() : fehlerfall.fehlerort())
        .containsExactly("a", passt);
    assertThat(fehler)
        .extracting(EdifactSyntaxFehler::grund, EdifactSyntaxFehler::komponentenposition)
        .containsExactly(Grund.WERT_UNGUELTIG, 2);
  }

  @Test
  void fehlerortMitZweiTextteilen() {
    var aperak =
        new AperakLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.APERAK,
                    APERAK_KOPF + "ERC+Z29'RFF+ACW:7'RFF+AGO:DOK1'FTX+Z02+++a:b'"));

    assertThat(aperak.anwendungsfehler().getFirst().fehlerort()).containsExactly("a", "b");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "FTX+Z02' | PFLICHTANGABE_FEHLT | 5 | 1",
        "FTX+Z02+++:b' | PFLICHTANGABE_FEHLT | 5 | 1",
        "FTX+Z02+++a:b:c' | WERT_UNGUELTIG | 5 | 3"
      })
  void fehlerortUnvollstaendig(String ftx, Grund grund, int element, int komponente) {
    assertThat(aperakFehler(APERAK_KOPF + "ERC+Z29'RFF+ACW:7'RFF+AGO:DOK1'" + ftx.strip()))
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, 11, element, komponente);
  }

  @Test
  void anwendungsfehlerOhneReferenzen() {
    var ohneAcw = aperakFehler(APERAK_KOPF + "ERC+Z29'RFF+AGO:DOK1'");
    var ohneAgo = aperakFehler(APERAK_KOPF + "ERC+Z29'RFF+ACW:7'");

    assertThat(ohneAcw.detail()).isEqualTo("RFF+ACW zum ERC fehlt");
    assertThat(ohneAcw.segmentposition()).isEqualTo(9);
    assertThat(ohneAgo.detail()).isEqualTo("RFF+AGO zum ERC fehlt");
    assertThat(ohneAgo.segmentposition()).isEqualTo(9);
  }

  @Test
  void liestContrlMitAllenEbenen() {
    var contrl =
        new ContrlLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.CONTRL,
                    "UCI+REF7+9910000000010:500+9920000000027:500+4'"
                        + "UCM+1+UTILMD:D:11A:UN:S2.2+4'UCS+3+13'UCS+5'UCD+12+3:2'UCD+39+2'"
                        + "UCM+2+UTILMD:D:11A:UN:S2.2+4+29+UNT+2'"));

    assertThat(contrl.antwort())
        .isEqualTo(
            new Contrl.Uebertragungsdateiantwort(
                "REF7",
                Contrl.Partnerangabe.aus(UtilmdTest.LIEFERANT),
                Contrl.Partnerangabe.aus(UtilmdTest.NETZBETREIBER),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.empty(),
                Optional.empty(),
                Optional.empty()));
    assertThat(contrl.nachrichten())
        .containsExactly(
            new Contrl.Nachrichtenantwort(
                "1",
                Nachrichtenkennung.UTILMD.alsDatenelement(),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(
                    new Contrl.Segmentfehler(3, OptionalInt.of(13), List.of()),
                    new Contrl.Segmentfehler(
                        5,
                        OptionalInt.empty(),
                        List.of(
                            new Contrl.Datenelementfehler(
                                12, new Contrl.Fehlerstelle(3, OptionalInt.of(2))),
                            new Contrl.Datenelementfehler(
                                39, new Contrl.Fehlerstelle(2, OptionalInt.empty())))))),
            new Contrl.Nachrichtenantwort(
                "2",
                Nachrichtenkennung.UTILMD.alsDatenelement(),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.of(29),
                Optional.of("UNT"),
                Optional.of(new Contrl.Fehlerstelle(2, OptionalInt.empty())),
                List.of()));
  }

  @Test
  void contrlUciMitFehlerstelleImUnb() {
    var contrl =
        new ContrlLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.CONTRL, "UCI+REF7+9910000000010:500+4000000000013:14+4+2+UNB+2:1'"));

    assertThat(contrl.antwort().fehlercode()).hasValue(2);
    assertThat(contrl.antwort().empfaenger())
        .isEqualTo(new Contrl.Partnerangabe("4000000000013", "14"));
    assertThat(contrl.antwort().fehlerstelle())
        .contains(new Contrl.Fehlerstelle(2, OptionalInt.of(1)));
    assertThat(new ContrlSchreiber().schreiben(contrl).getFirst().alsText(Trennzeichen.STANDARD))
        .isEqualTo("UCI+REF7+9910000000010:500+4000000000013:14+4+2+UNB+2:1'");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UCM+1+UTILMD:D:11A:UN:S2.2+4' | UNERWARTETES_SEGMENT | 2 | 1 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+5' | WERT_UNGUELTIG | 2 | 5 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4+100' | WERT_UNGUELTIG | 2 | 6 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4++UNB+0' | WERT_UNGUELTIG | 2 | 8 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4++UNB+:1' | PFLICHTANGABE_FEHLT | 2 | 8 | 1",
        "UCI+REF7++9920000000027:500+4' | PFLICHTANGABE_FEHLT | 2 | 3 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4'UCM+1+UTILMD:D:11A:UN:S2.2+7' | WERT_UNGUELTIG | 3 | 4 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4'UCM+1+UTILMD:D:11A:UN:S2.2+4'UCS+0' | WERT_UNGUELTIG | 4 | 2 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4'UCM+1+UTILMD:D:11A:UN:S2.2+4'UCS+3'UCD+12' | PFLICHTANGABE_FEHLT | 5 | 3 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4'UCM+1+UTILMD:D:11A:UN:S2.2+4'UCD+12+3' | UNERWARTETES_SEGMENT | 4 | 1 | 1",
        "UCI+REF7+9910000000010:500+9920000000027:500+4'BGM+1' | UNERWARTETES_SEGMENT | 3 | 1 | 1"
      })
  void ungueltigeContrl(String segmente, Grund grund, int position, int element, int komponente) {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                new ContrlLeser(Trennzeichen.STANDARD)
                    .lesen(Rohlinge.aus(Rohlinge.CONTRL, segmente.strip())));

    assertThat(fehler)
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @Test
  void ucmKopiertUnvollstaendigeNachrichtenkennung() {
    var contrl =
        new ContrlLeser(Trennzeichen.STANDARD)
            .lesen(
                Rohlinge.aus(
                    Rohlinge.CONTRL,
                    "UCI+REF7+9910000000010:500+9920000000027:500+4'UCM+1+UTILMD:D:11A:UN+4+13+UNH+3:5'"));

    assertThat(contrl.nachrichten().getFirst().kennung())
        .isEqualTo(Datenelement.of("UTILMD", "D", "11A", "UN"));
    assertThat(new ContrlSchreiber().schreiben(contrl).get(1).alsText(Trennzeichen.STANDARD))
        .isEqualTo("UCM+1+UTILMD:D:11A:UN+4+13+UNH+3:5'");
  }

  @Test
  void uciKopiertUngueltigeMarktpartnerUnveraendert() {
    var contrl =
        new ContrlLeser(Trennzeichen.STANDARD)
            .lesen(Rohlinge.aus(Rohlinge.CONTRL, "UCI+REF7+9910000000011:500+X1+4+12+UNB+3'"));

    assertThat(contrl.antwort().absender())
        .isEqualTo(new Contrl.Partnerangabe("9910000000011", "500"));
    assertThat(contrl.antwort().empfaenger()).isEqualTo(new Contrl.Partnerangabe("X1", ""));
    assertThat(new ContrlSchreiber().schreiben(contrl).getFirst().alsText(Trennzeichen.STANDARD))
        .isEqualTo("UCI+REF7+9910000000011:500+X1+4+12+UNB+3'");
  }

  static Stream<Arguments> modellregeln() {
    var lieferant = Contrl.Partnerangabe.aus(UtilmdTest.LIEFERANT);
    var stelle = new Contrl.Fehlerstelle(1, OptionalInt.empty());
    return Stream.of(
        regel("Fehlerstelle ab 1", () -> new Contrl.Fehlerstelle(0, OptionalInt.empty()), "n..3"),
        regel("Komponente bis 999", () -> new Contrl.Fehlerstelle(1, OptionalInt.of(1000)), "n..3"),
        regel(
            "Segmentposition ab 1",
            () -> new Contrl.Segmentfehler(0, OptionalInt.empty(), List.of()),
            "n..6"),
        regel(
            "Fehlercode im UCS",
            () -> new Contrl.Segmentfehler(1, OptionalInt.of(100), List.of()),
            "n..2"),
        regel("Fehlercode im UCD", () -> new Contrl.Datenelementfehler(100, stelle), "n..2"),
        regel(
            "Fehlercode im UCI",
            () ->
                new Contrl.Uebertragungsdateiantwort(
                    "R",
                    lieferant,
                    lieferant,
                    Contrl.Aktion.ZURUECKGEWIESEN,
                    OptionalInt.of(-1),
                    Optional.empty(),
                    Optional.empty()),
            "n..2"),
        regel(
            "Fehlercode im UCM",
            () -> nachrichtenantwort("1", Contrl.Aktion.ZURUECKGEWIESEN, OptionalInt.of(100)),
            "n..2"),
        regel(
            "UCM nur mit Aktion 4",
            () -> nachrichtenantwort("1", Contrl.Aktion.BESTAETIGT, OptionalInt.empty()),
            "nur 4"),
        regel(
            "UCM mit Referenz",
            () -> nachrichtenantwort("", Contrl.Aktion.ZURUECKGEWIESEN, OptionalInt.empty()),
            "Leere Angabe im UCM"),
        regel(
            "UCI ohne leeres Servicesegment",
            () ->
                new Contrl.Uebertragungsdateiantwort(
                    "R",
                    lieferant,
                    lieferant,
                    Contrl.Aktion.BESTAETIGT,
                    OptionalInt.empty(),
                    Optional.of(""),
                    Optional.empty()),
            "Leere Angabe im UCI"),
        regel("Partner mit Bezeichnung", () -> new Contrl.Partnerangabe("", "500"), "Bezeichnung"),
        regel("unbekannte Aktion", () -> Contrl.Aktion.ausCode("5"), "Unbekannte Aktion"),
        regel(
            "Anwendungsfehler ohne leere Vorgangsnummer",
            () -> new Aperak.Anwendungsfehler("Z10", "1", "D", Optional.of(""), List.of()),
            "Anwendungsfehler"),
        regel(
            "Fehlerort ohne leeren Textteil",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z29", "1", "D", Optional.empty(), List.of("Beginn zum", "")),
            "Anwendungsfehler"),
        regel(
            "Information ohne leeren Textteil",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z34", List.of("DTM+163", ""), "1", "D", Optional.empty(), List.of()),
            "Anwendungsfehler"),
        regel(
            "Information mit höchstens 512 Zeichen je Textteil",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z34", List.of("x".repeat(513)), "1", "D", Optional.empty(), List.of()),
            "512"),
        regel(
            "Fehlerort mit höchstens 512 Zeichen je Textteil",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z29", "1", "D", Optional.empty(), List.of("a", "x".repeat(513))),
            "512"),
        regel(
            "Information mit höchstens zwei Textteilen",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z34", List.of("a", "b", "c"), "1", "D", Optional.empty(), List.of()),
            "FTX+ABO"),
        regel(
            "Fehlerort mit höchstens zwei Textteilen",
            () ->
                new Aperak.Anwendungsfehler(
                    "Z29", "1", "D", Optional.empty(), List.of("a", "b", "c")),
            "FTX+Z02"),
        regel(
            "CONTRL mit passendem Kopf",
            () ->
                new Contrl(
                    new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
                    new Contrl.Uebertragungsdateiantwort(
                        "R",
                        lieferant,
                        lieferant,
                        Contrl.Aktion.BESTAETIGT,
                        OptionalInt.empty(),
                        Optional.empty(),
                        Optional.empty()),
                    List.of()),
            "CONTRL"));
  }

  @ParameterizedTest
  @MethodSource
  void modellregeln(ThrowingCallable bau, String meldung) {
    assertThatIllegalArgumentException().isThrownBy(bau).withMessageContaining(meldung);
  }

  @Test
  void leserWaehltNachTyp() {
    var leser = new Nachrichtenleser(Trennzeichen.STANDARD);

    assertThat(leser.lesen(Rohlinge.aus(Rohlinge.APERAK, APERAK_KOPF))).isInstanceOf(Aperak.class);
    assertThat(
            leser.lesen(
                Rohlinge.aus(Rohlinge.CONTRL, "UCI+REF7+9910000000010:500+9920000000027:500+7'")))
        .isInstanceOf(Contrl.class);
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> leser.lesen(Rohlinge.aus("INVOIC:D:06A:UN:2.8", "BGM+380+R1'")));
    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.detail()).isEqualTo("Nachrichtentyp ist nicht abgebildet");
    assertThat(fehler.segmentposition()).isEqualTo(1);
    assertThat(fehler.elementposition()).isEqualTo(3);
  }

  private static Arguments regel(String name, ThrowingCallable bau, String meldung) {
    return Arguments.of(Named.of(name, bau), meldung);
  }

  private static Contrl.Nachrichtenantwort nachrichtenantwort(
      String referenz, Contrl.Aktion aktion, OptionalInt fehlercode) {
    return new Contrl.Nachrichtenantwort(
        referenz,
        Nachrichtenkennung.UTILMD.alsDatenelement(),
        aktion,
        fehlercode,
        Optional.empty(),
        Optional.empty(),
        List.of());
  }

  private EdifactSyntaxFehler aperakFehler(String segmente) {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                new AperakLeser(Trennzeichen.STANDARD)
                    .lesen(Rohlinge.aus(Rohlinge.APERAK, segmente)));
    assertThat(fehler).as("Fehler für %s", segmente).isNotNull();
    return fehler;
  }
}
