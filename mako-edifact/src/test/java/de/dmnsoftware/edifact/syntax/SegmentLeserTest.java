package de.dmnsoftware.edifact.syntax;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SegmentLeserTest {

  private static final LeseGrenzen KNAPP = new LeseGrenzen(20, 3, 2, 60, 10, 10);

  @Test
  void liestSegmenteMitStandardzeichen() {
    var gelesen = alle("UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'");

    assertThat(gelesen)
        .extracting(GelesenesSegment::segment)
        .containsExactly(
            new Segment(
                "UNH", Datenelement.of("1"), Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2")),
            new Segment("BGM", Datenelement.of("E01"), Datenelement.of("DOK1")));
    assertThat(gelesen)
        .extracting(GelesenesSegment::fundstelle)
        .containsExactly(new Fundstelle(1, 0), new Fundstelle(2, 27));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '"',
      value = {
        "FTX+A?+B'   | A+B",
        "FTX+A?:B'   | A:B",
        "FTX+A?'B'   | A'B",
        "FTX+A??B'   | A?B",
        "FTX+A??'    | A?",
        "FTX+????'   | ??",
        "FTX+?' ?''  | ' '"
      })
  void freigabezeichenGibtTrennzeichenIhreBedeutungZurueck(String text, String erwartet) {
    assertThat(alle(text.strip()).getFirst().segment().komponente(0, 0)).isEqualTo(erwartet);
  }

  @Test
  void freigegebenesFreigabezeichenAmKomponentenendeTrenntNochKomponenten() {
    var ftx = alle("FTX+A??:B'").getFirst().segment();

    assertThat(ftx.element(0).komponenten()).containsExactly("A?", "B");
  }

  @Test
  void unaMitAbweichendenZeichen() {
    var leser = leser("UNA*#,! ~UNB#UNOC*3#A!#B!*C!!~DTM#1*2,5~");
    var gelesen = new ArrayList<GelesenesSegment>();
    leser.forEachRemaining(gelesen::add);

    assertThat(leser.trennzeichen()).isEqualTo(Trennzeichen.ausUna("*#,! ~"));
    assertThat(gelesen.get(0).segment())
        .isEqualTo(new Segment("UNB", Datenelement.of("UNOC", "3"), Datenelement.of("A#B*C!")));
    assertThat(gelesen.get(1).segment().element(0).komponenten()).containsExactly("1", "2,5");
    assertThat(gelesen.get(0).fundstelle()).isEqualTo(new Fundstelle(1, 9));
  }

  @Test
  void zeilenumbruecheZwischenSegmentenWerdenUebergangen() {
    var gelesen = alle("UNA:+.? '\r\nAAA+1'\nBBB+2'\r\n\r\nCCC'\r\n");

    assertThat(gelesen).extracting(g -> g.segment().tag()).containsExactly("AAA", "BBB", "CCC");
    assertThat(gelesen).extracting(g -> g.fundstelle().byteOffset()).containsExactly(11L, 18L, 28L);
  }

  @Test
  void leereElementeUndKomponentenBleibenErhalten() {
    var gelesen = alle("LOC+Z16+123:::2'XXX+A+'YYY+A:'ZZZ'QQQ++'");

    assertThat(gelesen.get(0).segment().element(1).komponenten())
        .containsExactly("123", "", "", "2");
    assertThat(gelesen.get(1).segment().elemente())
        .containsExactly(Datenelement.of("A"), Datenelement.of(""));
    assertThat(gelesen.get(2).segment().elemente()).containsExactly(Datenelement.of("A", ""));
    assertThat(gelesen.get(3).segment().elemente()).isEmpty();
    assertThat(gelesen.get(4).segment().elemente()).hasSize(2);
  }

  @Test
  void liestLatin1() {
    var bytes = new byte[] {'F', 'T', 'X', '+', (byte) 0xC4, (byte) 0xDF, '\''};

    assertThat(new SegmentLeser(new ByteArrayInputStream(bytes)).next().segment().qualifier())
        .isEqualTo("Äß");
  }

  @Test
  void leereDateiHatKeineSegmente() {
    var leser = leser("");

    assertThat(leser.hasNext()).isFalse();
    assertThat(leser.trennzeichen()).isEqualTo(Trennzeichen.STANDARD);
    assertThatThrownBy(leser::next).isInstanceOf(NoSuchElementException.class);
  }

  @Test
  void endeMittenImSegment() {
    var fehler = fehler("UNB+A'UNH+1:X");

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_ENDE);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 13));
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.komponentenposition()).isEqualTo(2);
    assertThat(fehler.auszug()).isEqualTo("UNH+1:X");
  }

  @Test
  void unaUnvollstaendig() {
    var fehler = fehler("UNA:+");

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_ENDE);
    assertThat(fehler.fundstelle().segmentnummer()).isZero();
  }

  @Test
  void freigabeVorGewoehnlichemZeichen() {
    var fehler = fehler("AAA'BBB+x?y'");

    assertThat(fehler.grund()).isEqualTo(Grund.FREIGABE_UNGUELTIG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 9));
    assertThat(fehler.elementposition()).isEqualTo(2);
  }

  @Test
  void freigabeAmDateiende() {
    var fehler = fehler("AAA+x?");

    assertThat(fehler.grund()).isEqualTo(Grund.FREIGABE_UNGUELTIG);
    assertThat(fehler.detail()).isEqualTo("am Dateiende");
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 5));
  }

  @Test
  void freigabeVorReserviertemZeichen() {
    assertThat(fehler("FTX+a? b'").grund()).isEqualTo(Grund.FREIGABE_UNGUELTIG);
  }

  @Test
  void steuerzeichenImSegment() {
    var fehler = fehler("AAA'BBB+1:2\u00013'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 11));
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.komponentenposition()).isEqualTo(2);
    assertThat(fehler.auszug()).isEqualTo("BBB+1:2\\x01");
  }

  @Test
  void zeilenumbruchInnerhalbEinesSegments() {
    assertThat(fehler("AAA+1\r\n2'").grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
  }

  @Test
  void zeilenumbruchVorDemErstenSegment() {
    var fehler = fehler("\r\nUNB+UNOC:3'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 0));
  }

  @Test
  void steuerzeichenAusDemC1Bereich() {
    var bytes = new byte[] {'A', 'A', 'A', '+', (byte) 0x85, '\''};

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> new SegmentLeser(new ByteArrayInputStream(bytes)).next());

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
  }

  @Test
  void unaMitDoppeltemZeichen() {
    var fehler = fehler("UNA::.? 'AAA'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNA_UNGUELTIG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(0, 0));
    assertThat(fehler.auszug()).isEqualTo("UNA::.? '");
  }

  @Test
  void unaMitBuchstabe() {
    assertThat(fehler("UNAx+.? 'AAA'").grund()).isEqualTo(Grund.UNA_UNGUELTIG);
  }

  @Test
  void unaNachDemAnfang() {
    var fehler = fehler("AAA'UNA+1'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_SEGMENT);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 4));
  }

  @Test
  void kleineBuchstabenInDerKennung() {
    var fehler = fehler("AAA'unb+1'");

    assertThat(fehler.grund()).isEqualTo(Grund.SEGMENTKENNUNG_UNGUELTIG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 4));
    assertThat(fehler.elementposition()).isEqualTo(1);
  }

  @Test
  void kennungMitKomponenten() {
    assertThat(fehler("UNH:1+2'").grund()).isEqualTo(Grund.SEGMENTKENNUNG_UNGUELTIG);
  }

  @Test
  void leeresSegment() {
    assertThat(fehler("AAA''").grund()).isEqualTo(Grund.SEGMENTKENNUNG_UNGUELTIG);
  }

  @Test
  void segmentUeberDerLaengengrenze() {
    var fehler = fehler("AAA'BBB+12345678901234567'", KNAPP);

    assertThat(fehler.grund()).isEqualTo(Grund.SEGMENT_ZU_LANG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 24));
  }

  @Test
  void zuVieleElemente() {
    var fehler = fehler("AAA+1+2+3+4'", KNAPP);

    assertThat(fehler.grund()).isEqualTo(Grund.ZU_VIELE_ELEMENTE);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 9));
    assertThat(fehler.elementposition()).isZero();
    assertThat(fehler.inNachricht("1", Datenelement.LEER, 3).ebene())
        .isEqualTo(EdifactSyntaxFehler.Ebene.UCS);
  }

  @Test
  void dreiElementeSindAnDerGrenzeErlaubt() {
    assertThat(alle("AAA+1+2+3'", KNAPP).getFirst().segment().elemente()).hasSize(3);
  }

  @Test
  void zuVieleKomponenten() {
    var fehler = fehler("AAA+1:2:3'", KNAPP);

    assertThat(fehler.grund()).isEqualTo(Grund.ZU_VIELE_KOMPONENTEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 7));
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.komponentenposition()).isEqualTo(3);
  }

  @Test
  void dateiUeberDerGroessengrenze() {
    var fehler = fehler("AAA+1'".repeat(11), KNAPP);

    assertThat(fehler.grund()).isEqualTo(Grund.DATEI_ZU_GROSS);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(11, 60));
  }

  @Test
  void endloseZeilenumbruecheStossenAnDieGroessengrenze() {
    assertThat(fehler("AAA'" + "\r\n".repeat(100), KNAPP).grund()).isEqualTo(Grund.DATEI_ZU_GROSS);
  }

  @Test
  void auszugHatHoechstensVierzigZeichen() {
    var fehler = fehler("FTX+" + "x".repeat(100) + "\u0002'");

    assertThat(fehler.auszug()).hasSize(40).endsWith("x\\x02");
    assertThat(fehler.getMessage())
        .isEqualTo("Segment 1, Byte 104, FTX, Element 2, Komponente 1: Ungültiges Zeichen");
  }

  @Test
  void meldungNenntKeineDateiwerte() {
    var fehler = fehler("LOC+Z16+5123456789?5'");

    assertThat(fehler.getMessage())
        .isEqualTo(
            "Segment 1, Byte 18, LOC+Z16, Element 3, Komponente 1: "
                + "Freigabezeichen ohne gültiges Folgezeichen")
        .doesNotContain("5123456789");
    assertThat(fehler.auszug()).contains("5123456789");
  }

  @Test
  void unaFehlerMitZeilenumbruchLandetEscaptImDetail() {
    var fehler = fehler("UNA:+.? \nAAA'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNA_UNGUELTIG);
    assertThat(fehler.detail()).isEqualTo("UNA6 taugt nicht als Trennzeichen").doesNotContain("\n");
    assertThat(fehler.getMessage()).doesNotContain("\n");
  }

  @ParameterizedTest
  @ValueSource(ints = {0x00, 0x01, 0x1F, 0x7F, 0x80, 0x9F})
  void steuerzeichenGrenzenBeimLesen(int zeichen) {
    var bytes = new byte[] {'A', 'A', 'A', '\'', 'B', 'B', 'B', '+', 'x', (byte) zeichen, '\''};

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> new SegmentLeser(new ByteArrayInputStream(bytes)).forEachRemaining(g -> {}));

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 9));
  }

  @ParameterizedTest
  @ValueSource(ints = {0x20, 0x7E, 0xA0, 0xFF})
  void zeichenAnDenGrenzenSindErlaubt(int zeichen) {
    var bytes = new byte[] {'B', 'B', 'B', '+', (byte) zeichen, '\''};

    assertThat(new SegmentLeser(new ByteArrayInputStream(bytes)).next().segment().qualifier())
        .isEqualTo(String.valueOf((char) zeichen));
  }

  @Test
  void nulAmSegmentanfangIstKeinDateiende() {
    var fehler = fehler("AAA'\u0000BBB'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNGUELTIGES_ZEICHEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 4));
  }

  @Test
  void nachEinemFehlerLiefertDerLeserNichtsMehr() {
    var leser = leser("AAA+x?y'BBB+z'");

    assertThatThrownBy(leser::hasNext).isInstanceOf(EdifactSyntaxFehler.class);
    assertThatThrownBy(leser::hasNext).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(leser::next).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void nachEinemUnaFehlerLiefertDerLeserNichtsMehr() {
    var leser = leser("UNA::.? 'AAA'");

    assertThatThrownBy(leser::trennzeichen).isInstanceOf(EdifactSyntaxFehler.class);
    assertThatThrownBy(leser::trennzeichen).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void unterbrechungGreiftAuchInEndlosenZeilenumbruechen() throws InterruptedException {
    var umbrueche =
        new InputStream() {
          @Override
          public int read() {
            return '\n';
          }

          @Override
          public int read(byte[] ziel, int versatz, int laenge) {
            Arrays.fill(ziel, versatz, versatz + laenge, (byte) '\n');
            return laenge;
          }
        };
    var leser =
        new SegmentLeser(
            new SequenceInputStream(
                new ByteArrayInputStream("AAA'".getBytes(ISO_8859_1)), umbrueche));
    var abbruch = new AtomicReference<Throwable>();
    var faden =
        Thread.ofPlatform()
            .start(() -> abbruch.set(catchThrowable(() -> leser.forEachRemaining(g -> {}))));

    faden.interrupt();
    faden.join(Duration.ofSeconds(5));

    assertThat(faden.isAlive()).isFalse();
    assertThat(abbruch.get())
        .isInstanceOf(EdifactLesefehler.class)
        .hasMessageContaining("abgebrochen");
  }

  @ParameterizedTest
  @CsvSource({
    "4, 1, 1, 1, 2, 1, ''",
    "3, 1, 1, 1, 2, 1, Lesegrenzen zu klein",
    "4, 0, 1, 1, 2, 1, Lesegrenzen zu klein",
    "4, 1, 0, 1, 2, 1, Lesegrenzen zu klein",
    "4, 1, 1, 0, 2, 1, Lesegrenzen zu klein",
    "4, 1, 1, 1, 1, 1, Lesegrenzen zu klein",
    "4, 1, 1, 1, 2, 0, Lesegrenzen zu klein",
    "4, 1, 1, 1, 999999, 999999, ''",
    "4, 1, 1, 1, 1000000, 1, n..6",
    "4, 1, 1, 1, 2, 1000000, n..6"
  })
  void grenzwerteDerLesegrenzen(
      int laenge,
      int elemente,
      int komponenten,
      long bytes,
      int segmente,
      int nachrichten,
      String meldung) {
    ThrowingCallable bau =
        () -> new LeseGrenzen(laenge, elemente, komponenten, bytes, segmente, nachrichten);
    if (meldung.isEmpty()) {
      assertThatNoException().isThrownBy(bau);
    } else {
      assertThatIllegalArgumentException().isThrownBy(bau).withMessageContaining(meldung);
    }
  }

  private static SegmentLeser leser(String text) {
    return new SegmentLeser(new ByteArrayInputStream(text.getBytes(ISO_8859_1)));
  }

  private static List<GelesenesSegment> alle(String text) {
    return alle(text, LeseGrenzen.STANDARD);
  }

  private static List<GelesenesSegment> alle(String text, LeseGrenzen grenzen) {
    var gelesen = new ArrayList<GelesenesSegment>();
    new SegmentLeser(new ByteArrayInputStream(text.getBytes(ISO_8859_1)), grenzen)
        .forEachRemaining(gelesen::add);
    return gelesen;
  }

  private static EdifactSyntaxFehler fehler(String text) {
    return fehler(text, LeseGrenzen.STANDARD);
  }

  private static EdifactSyntaxFehler fehler(String text, LeseGrenzen grenzen) {
    var fehler = catchThrowableOfType(EdifactSyntaxFehler.class, () -> alle(text, grenzen));
    assertThat(fehler).as("Syntaxfehler für %s", text).isNotNull();
    return fehler;
  }

  @Test
  void unterbrochenerThreadBrichtVorDemNaechstenSegmentAb() {
    var leser = new SegmentLeser(new ByteArrayInputStream("UNH+1'BGM+E01'".getBytes(ISO_8859_1)));
    leser.next();

    Thread.currentThread().interrupt();
    try {
      var fehler = catchThrowableOfType(EdifactLesefehler.class, leser::next);

      assertThat(fehler).hasMessageContaining("abgebrochen");
      assertThat(fehler.byteOffset()).isEqualTo(6);
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void unterbrechungMittenImSegmentGreiftBeimNachfuellen() {
    var text = "UNH+1+UTILMD:D:11A:UN:S2.2'".getBytes(ISO_8859_1);
    var tropfen =
        new InputStream() {
          private int gelesen;

          @Override
          public int read() {
            if (gelesen == text.length) {
              return -1;
            }
            if (gelesen == 14) {
              Thread.currentThread().interrupt();
            }
            return text[gelesen++] & 0xFF;
          }

          @Override
          public int read(byte[] ziel, int versatz, int laenge) {
            int zeichen = read();
            if (zeichen < 0) {
              return -1;
            }
            ziel[versatz] = (byte) zeichen;
            return 1;
          }
        };

    try {
      var fehler =
          catchThrowableOfType(EdifactLesefehler.class, () -> new SegmentLeser(tropfen).next());

      assertThat(fehler.byteOffset()).isEqualTo(15);
    } finally {
      Thread.interrupted();
    }
  }
}
