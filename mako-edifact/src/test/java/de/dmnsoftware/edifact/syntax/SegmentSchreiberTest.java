package de.dmnsoftware.edifact.syntax;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SegmentSchreiberTest {

  private final ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();

  @Test
  void schreibtOhneUnaUndOhneZeilenumbruch() throws IOException {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD);

    schreiber.schreibe(new Segment("UNH", Datenelement.of("1"), Datenelement.of("APERAK", "D")));
    schreiber.schreibe(new Segment("DTM", Datenelement.of("137", "202611230800+00", "303")));
    schreiber.flush();

    assertThat(ausgabe.toString(ISO_8859_1))
        .isEqualTo("UNH+1+APERAK:D'DTM+137:202611230800?+00:303'");
  }

  @Test
  void schreibtUnaWennVorgegeben() throws IOException {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD.mitUna());

    schreiber.schreibe(new Segment("AAA"));
    schreiber.schreibe(new Segment("BBB"));

    assertThat(ausgabe.toString(ISO_8859_1)).isEqualTo("UNA:+.? 'AAA'BBB'");
  }

  @Test
  void schreibtMitAbweichendenZeichen() throws IOException {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.ausUna("*#,! ~"));

    schreiber.schreibe(new Segment("QTY", Datenelement.of("220", "1,5"), Datenelement.of("#*!~")));

    assertThat(schreiber.trennzeichen().komponente()).isEqualTo('*');
    assertThat(ausgabe.toString(ISO_8859_1)).isEqualTo("UNA*#,! ~QTY#220*1,5#!#!*!!!~~");
  }

  @Test
  void schreibtLatin1() throws IOException {
    new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD)
        .schreibe(new Segment("FTX", Datenelement.of("Öl")));

    assertThat(ausgabe.toByteArray()).containsExactly('F', 'T', 'X', '+', 0xD6, 'l', '\'');
  }

  @Test
  void steuerzeichenWirdAbgelehnt() throws IOException {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD);
    schreiber.schreibe(new Segment("AAA"));

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                schreiber.schreibe(
                    new Segment("FTX", Datenelement.of("AAO"), Datenelement.of("a", "b\nc"))));

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 4));
    assertThat(fehler.elementposition()).isEqualTo(3);
    assertThat(fehler.komponentenposition()).isEqualTo(2);
    assertThat(fehler.auszug()).isEqualTo("FTX+AAO+a:b\\x0Ac'");
    assertThat(ausgabe.toString(ISO_8859_1)).isEqualTo("AAA'");
  }

  @Test
  void zeichenAusserhalbVonLatin1WirdAbgelehnt() {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD);

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> schreiber.schreibe(new Segment("MOA", Datenelement.of("9", "5 €"))));

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.detail()).isEqualTo("U+20AC");
  }

  @ParameterizedTest
  @ValueSource(ints = {0x00, 0x1F, 0x7F, 0x9F, 0x100, 0x20AC})
  void ungueltigeZeichenAnDenGrenzen(int zeichen) {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD);

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> schreiber.schreibe(new Segment("FTX", Datenelement.of("a" + (char) zeichen))));

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.detail()).isEqualTo("U+%04X".formatted(zeichen));
  }

  @ParameterizedTest
  @ValueSource(ints = {0x20, 0x7E, 0xA0, 0xFF})
  void gueltigeZeichenAnDenGrenzen(int zeichen) throws IOException {
    new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD)
        .schreibe(new Segment("FTX", Datenelement.of(String.valueOf((char) zeichen))));

    assertThat(ausgabe.toByteArray()).containsExactly('F', 'T', 'X', '+', zeichen, '\'');
  }

  @Test
  void segmentlaengeGiltAuchBeimSchreiben() throws IOException {
    var grenzen = new LeseGrenzen(10, 99, 99, 1_000, 10, 10);
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD, grenzen);
    schreiber.schreibe(new Segment("FTX", Datenelement.of("12345")));

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> schreiber.schreibe(new Segment("FTX", Datenelement.of("1234?"))));

    assertThat(fehler.grund()).isEqualTo(Grund.SEGMENT_ZU_LANG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 10));
    assertThat(ausgabe.toString(ISO_8859_1)).isEqualTo("FTX+12345'");
  }

  @Test
  void mehrereSegmenteWerdenGanzOderGarNichtGeschrieben() {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD.mitUna());

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                schreiber.schreibe(
                    List.of(
                        new Segment("AAA"),
                        new Segment("BBB"),
                        new Segment("CCC", Datenelement.of("\u0001")))));

    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(3, 17));
    assertThat(ausgabe.size()).isZero();
  }

  @Test
  void nachEinemFehlerIstDerSchreiberUnbrauchbar() {
    var schreiber = new SegmentSchreiber(ausgabe, Trennzeichen.STANDARD);

    assertThatThrownBy(() -> schreiber.schreibe(new Segment("FTX", Datenelement.of("\u0007"))))
        .isInstanceOf(EdifactSyntaxFehler.class);
    assertThatThrownBy(() -> schreiber.schreibe(new Segment("AAA")))
        .isInstanceOf(IllegalStateException.class);
    assertThat(ausgabe.size()).isZero();
  }
}
