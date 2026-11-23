package de.dmnsoftware.edifact.interchange;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class InterchangeSchreiberTest {

  static final MarktpartnerId LIEFERANT = new MarktpartnerId("9910000000010", Vergabestelle.BDEW);
  static final MarktpartnerId NETZBETREIBER =
      new MarktpartnerId("9920000000027", Vergabestelle.BDEW);
  static final Instant ERSTELLT = Instant.parse("2026-11-23T08:15:00Z");

  private final ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();

  @Test
  void setztHuelleUndZaehlerSelbst() throws IOException {
    var kopf =
        new Interchangekopf(LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false);
    var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, kopf);

    schreiber.nachricht(
        new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
        List.of(new Segment("BGM", Datenelement.of("E01"), Datenelement.of("DOK1"))));
    schreiber.nachricht(
        new Nachrichtenkopf(
            "2",
            Nachrichtenkennung.UTILMD,
            Optional.of("REF0"),
            Optional.of(new Uebermittlungsstatus(1, Optional.empty()))),
        List.of());
    schreiber.abschliessen();

    assertThat(ausgabe.toString(ISO_8859_1))
        .isEqualTo(
            "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1'"
                + "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'UNT+3+1'"
                + "UNH+2+UTILMD:D:11A:UN:S2.2+REF0+1'UNT+2+2'"
                + "UNZ+2+REF1'");
  }

  @Test
  void unbMitAnwendungsreferenzUndTestkennzeichen() throws IOException {
    var kopf =
        new Interchangekopf(
            LIEFERANT,
            new MarktpartnerId("4000000000013", Vergabestelle.GS1),
            ERSTELLT,
            "A-1|{}!~ÄÖÜ",
            Optional.of("TL"),
            true);

    assertThat(kopf.alsUnb().alsText(Trennzeichen.STANDARD))
        .isEqualTo(
            "UNB+UNOC:3+9910000000010:500+4000000000013:14+261123:0815+A-1|{}!~ÄÖÜ++TL++++1'");
  }

  @Test
  void antwortGehtAuchAnEinenRohenEmpfaenger() throws IOException {
    var unb =
        Interchangekopf.unb(
            Datenelement.of(LIEFERANT.id(), "500"),
            Datenelement.of("9920000000028", "500"),
            ERSTELLT,
            "77",
            Optional.empty(),
            false);
    var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, unb);

    schreiber.nachricht(new Nachrichtenkopf("1", Nachrichtenkennung.CONTRL), List.of());
    schreiber.abschliessen();

    assertThat(ausgabe.toString(ISO_8859_1))
        .isEqualTo(
            "UNB+UNOC:3+9910000000010:500+9920000000028:500+261123:0815+77'"
                + "UNH+1+CONTRL:D:3:UN:2.0b'UNT+2+1'UNZ+1+77'");
  }

  static Stream<Arguments> ungueltigeRoheKoepfe() {
    var partner = Datenelement.of(LIEFERANT.id(), "500");
    return Stream.of(
        Arguments.of(partner, Datenelement.LEER, ERSTELLT, "77", "Absender und Empfänger"),
        Arguments.of(Datenelement.of("", ""), partner, ERSTELLT, "77", "Absender und Empfänger"),
        Arguments.of(partner, partner, ERSTELLT, "a", "Zeichenregel"),
        Arguments.of(partner, partner, ERSTELLT.plusSeconds(1), "77", "JJMMTT:HHMM"));
  }

  @ParameterizedTest
  @MethodSource("ungueltigeRoheKoepfe")
  void roherKopfFolgtDenselbenRegeln(
      Datenelement absender,
      Datenelement empfaenger,
      Instant erstellt,
      String referenz,
      String meldung) {
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            Interchangekopf.unb(absender, empfaenger, erstellt, referenz, Optional.empty(), false))
        .withMessageContaining(meldung);
  }

  @Test
  void roherKopfMussEinUnbMitReferenzSein() {
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new InterchangeSchreiber(
                ausgabe, Trennzeichen.STANDARD, new Segment("UNH", Datenelement.of("1"))));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new InterchangeSchreiber(
                ausgabe, Trennzeichen.STANDARD, new Segment("UNB", Datenelement.of("UNOC", "3"))));
    assertThat(ausgabe.size()).isZero();
  }

  @Test
  void geschriebenesWirdWiederGelesen() throws IOException {
    var kopf =
        new Interchangekopf(LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.of("EM"), true);
    var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.ausUna("*#,! ~"), kopf);
    schreiber.nachricht(
        new Nachrichtenkopf("1", Nachrichtenkennung.MSCONS),
        List.of(new Segment("QTY", Datenelement.of("220", "1,5"))));
    schreiber.abschliessen();

    var leser = InterchangeLeserTest.leser(ausgabe.toString(ISO_8859_1));

    assertThat(leser.kopf()).isEqualTo(kopf);
    assertThat(InterchangeLeserTest.alle(leser)).hasSize(4);
  }

  @Test
  void huellsegmenteSetztNurDerSchreiber() throws IOException {
    var schreiber =
        new InterchangeSchreiber(
            ausgabe,
            Trennzeichen.STANDARD,
            new Interchangekopf(
                LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false));

    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            schreiber.nachricht(
                new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
                List.of(new Segment("UNT", Datenelement.of("2"), Datenelement.of("1")))));
  }

  @Test
  void ohneNachrichtKeinAbschluss() throws IOException {
    var schreiber =
        new InterchangeSchreiber(
            ausgabe,
            Trennzeichen.STANDARD,
            new Interchangekopf(
                LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false));

    assertThatIllegalStateException().isThrownBy(schreiber::abschliessen);
  }

  @Test
  void nachrichtMitFehlerhaftemSegmentHinterlaesstNichts() throws IOException {
    var schreiber =
        new InterchangeSchreiber(
            ausgabe,
            Trennzeichen.STANDARD,
            new Interchangekopf(
                LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false));
    int vorher = ausgabe.size();

    assertThatThrownBy(() ->
            schreiber.nachricht(
                new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
                List.of(
                    new Segment("BGM", Datenelement.of("E01")),
                    new Segment("FTX", Datenelement.of("\u0001")))))
        .isInstanceOf(EdifactSyntaxFehler.class);

    assertThat(ausgabe.size()).isEqualTo(vorher);
    assertThatThrownBy(schreiber::abschliessen).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() ->
            schreiber.nachricht(new Nachrichtenkopf("2", Nachrichtenkennung.UTILMD), List.of()))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void schreiberHaeltSegmentUndNachrichtenzahlEin() throws IOException {
    var grenzen = new LeseGrenzen(8_192, 99, 99, 10_000, 3, 1);
    var kopf =
        new Interchangekopf(LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false);
    var bgm = new Segment("BGM", Datenelement.of("E01"));

    var zuLang = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, grenzen, kopf);
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            zuLang.nachricht(
                new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD), List.of(bgm, bgm)))
        .withMessageContaining("mehr als 3 Segmente");

    var zuViele =
        new InterchangeSchreiber(new ByteArrayOutputStream(), Trennzeichen.STANDARD, grenzen, kopf);
    zuViele.nachricht(new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD), List.of(bgm));
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> zuViele.nachricht(new Nachrichtenkopf("2", Nachrichtenkennung.UTILMD), List.of()))
        .withMessageContaining("mehr als 1 Nachrichten");
  }

  @Test
  void abschliessenLeertDenPuffer() throws IOException {
    var gepuffert = new BufferedOutputStream(ausgabe, 64 * 1024);
    var schreiber =
        new InterchangeSchreiber(
            gepuffert,
            Trennzeichen.STANDARD,
            new Interchangekopf(
                LIEFERANT, NETZBETREIBER, ERSTELLT, "REF1", Optional.empty(), false));
    schreiber.nachricht(new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD), List.of());

    schreiber.abschliessen();

    assertThat(ausgabe.toString(ISO_8859_1)).endsWith("UNT+2+1'UNZ+1+REF1'");
  }

  static Stream<Arguments> kopfregeln() {
    return Stream.of(
        Arguments.of("ref", ERSTELLT, Optional.empty(), "Zeichenregel"),
        Arguments.of("A".repeat(15), ERSTELLT, Optional.empty(), "Zeichenregel"),
        Arguments.of("REF1", ERSTELLT.plusSeconds(1), Optional.empty(), "JJMMTT:HHMM"),
        Arguments.of(
            "REF1", Instant.parse("2100-01-01T00:00:00Z"), Optional.empty(), "JJMMTT:HHMM"),
        Arguments.of(
            "REF1", Instant.parse("1999-12-31T23:59:00Z"), Optional.empty(), "JJMMTT:HHMM"),
        Arguments.of("REF1", ERSTELLT, Optional.of(""), "Anwendungsreferenz"));
  }

  @ParameterizedTest
  @MethodSource("kopfregeln")
  void kopfregelnAusDenAllgemeinenFestlegungen(
      String referenz, Instant erstellt, Optional<String> anwendungsreferenz, String meldung) {
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Interchangekopf(
                LIEFERANT, NETZBETREIBER, erstellt, referenz, anwendungsreferenz, false))
        .withMessageContaining(meldung);
  }

  @Test
  void kopfregelnFuerNachrichten() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Nachrichtenkopf("", Nachrichtenkennung.UTILMD))
        .withMessageContaining("an..14");
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD, Optional.of(""), Optional.empty()))
        .withMessageContaining("Zuordnungsreferenz");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Uebermittlungsstatus(100, Optional.empty()))
        .withMessageContaining("n..2");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Uebermittlungsstatus(1, Optional.of("X")))
        .withMessageContaining("C oder F");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Nachrichtenkennung("UTILMD", "D", "11A", "UN", ""))
        .withMessageContaining("unvollständig");
  }
}
