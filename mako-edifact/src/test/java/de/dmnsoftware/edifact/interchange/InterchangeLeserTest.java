package de.dmnsoftware.edifact.interchange;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.EdifactLesefehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Fundstelle;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InterchangeLeserTest {

  static final String UNB = "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1'";
  static final String UTILMD = "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'UNT+3+1'";
  static final String UNZ = "UNZ+1+REF1'";

  @Test
  void liestKopfUndMehrereNachrichten() {
    var leser =
        leser(
            "UNA:+.? 'UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1++EM++++1'"
                + "UNH+1+MSCONS:D:04B:UN:2.5'BGM+7+M1+9'UNT+3+1'"
                + "UNH+2+MSCONS:D:04B:UN:2.5+REF0+2:F'UNT+2+2'"
                + "UNZ+2+REF1'");

    assertThat(leser.trennzeichen()).isEqualTo(Trennzeichen.STANDARD.mitUna());
    assertThat(leser.kopf())
        .extracting(
            Interchangekopf::absender,
            Interchangekopf::empfaenger,
            Interchangekopf::erstellt,
            Interchangekopf::referenz,
            Interchangekopf::anwendungsreferenz,
            Interchangekopf::test)
        .containsExactly(
            new MarktpartnerId("9910000000010", Vergabestelle.BDEW),
            new MarktpartnerId("9920000000027", Vergabestelle.BDEW),
            Instant.parse("2026-11-23T08:15:00Z"),
            "REF1",
            Optional.of("EM"),
            true);
    var ereignisse = alle(leser);
    assertThat(ereignisse)
        .extracting(e -> e.getClass().getSimpleName())
        .containsExactly(
            "NachrichtBeginn",
            "Nutzsegment",
            "NachrichtEnde",
            "NachrichtBeginn",
            "NachrichtEnde",
            "InterchangeEnde");
    assertThat(ereignisse.get(1))
        .isInstanceOfSatisfying(
            Ereignis.Nutzsegment.class,
            nutz -> {
              assertThat(nutz.position()).isEqualTo(2);
              assertThat(nutz.segment().fundstelle()).isEqualTo(new Fundstelle(3, 108));
            });
    assertThat(ereignisse.get(3))
        .isInstanceOfSatisfying(
            Ereignis.NachrichtBeginn.class,
            beginn ->
                assertThat(beginn.kopf())
                    .isEqualTo(
                        new Nachrichtenkopf(
                            "2",
                            Nachrichtenkennung.MSCONS,
                            Optional.of("REF0"),
                            Optional.of(new Uebermittlungsstatus(2, Optional.of("F"))))));
    assertThat(leser.hasNext()).isFalse();
    assertThatThrownBy(leser::next).isInstanceOf(NoSuchElementException.class);
  }

  @Test
  void ohneUnaMitZeilenumbruechen() {
    var leser = leser(UNB + "\r\n" + UTILMD.replace("'", "'\n") + UNZ + "\r\n");

    assertThat(leser.trennzeichen()).isEqualTo(Trennzeichen.STANDARD);
    assertThat(leser.kopf().test()).isFalse();
    assertThat(leser.kopf().anwendungsreferenz()).isEmpty();
    assertThat(alle(leser)).hasSize(4);
  }

  @Test
  void falscheSegmentzahlImUnt() {
    var fehler = fehler(UNB + "UNH+7+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'UNT+4+7'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.ZAEHLER_FALSCH);
    assertThat(fehler.contrlCode()).isEqualTo(29);
    assertThat(fehler.nachrichtenreferenz()).contains("7");
    assertThat(fehler.segmentposition()).isEqualTo(3);
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(4);
    assertThat(fehler.auszug()).isEqualTo("UNT+4+7'");
  }

  @Test
  void falscheReferenzImUnt() {
    var fehler = fehler(UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'UNT+2+2'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.REFERENZ_FALSCH);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(3, 91));
    assertThat(fehler.elementposition()).isEqualTo(3);
    assertThat(fehler.nachrichtenreferenz()).contains("1");
  }

  @Test
  void falscheNachrichtenzahlImUnz() {
    var fehler = fehler(UNB + UTILMD + "UNZ+2+REF1'");

    assertThat(fehler.grund()).isEqualTo(Grund.ZAEHLER_FALSCH);
    assertThat(fehler.nachrichtenreferenz()).isEmpty();
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(5);
  }

  @Test
  void falscheReferenzImUnz() {
    assertThat(fehler(UNB + UTILMD + "UNZ+1+REF2'").grund()).isEqualTo(Grund.REFERENZ_FALSCH);
  }

  @Test
  void interchangeOhneNachricht() {
    var fehler = fehler(UNB + "UNZ+0+REF1'");

    assertThat(fehler.grund()).isEqualTo(Grund.KEINE_NACHRICHT);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(2, 64));
    assertThat(fehler.contrlCode()).isEqualTo(32);
  }

  @Test
  void funktionsgruppeIstNichtErlaubt() {
    var fehler = fehler(UNB + "UNG+UTILMD+X'" + UTILMD + "UNE+1+X'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_SEGMENT);
    assertThat(fehler.detail()).contains("Funktionsgruppen");
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(2);
  }

  @Test
  void datenVorDemUnb() {
    var fehler = fehler("UNH+1+UTILMD:D:11A:UN:S2.2'" + UNB);

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_SEGMENT);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 0));
  }

  @Test
  void datenNachDemUnz() {
    var fehler = fehler(UNB + UTILMD + UNZ + "UNH+2'");

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_SEGMENT);
    assertThat(fehler.detail()).isEqualTo("Daten nach UNZ");
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(6);
  }

  @Test
  void segmentAusserhalbEinerNachricht() {
    assertThat(fehler(UNB + "BGM+E01'" + UNZ).grund()).isEqualTo(Grund.UNERWARTETES_SEGMENT);
  }

  @Test
  void unzFehlt() {
    var fehler = fehler(UNB + UTILMD);

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_ENDE);
    assertThat(fehler.detail()).isEqualTo("UNZ fehlt");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'                 | 3",
        "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1'UNZ+1+REF1'      | 3",
        "UNH+1+UTILMD:D:11A:UN:S2.2'UNH+2+UTILMD:D:11A:UN:S2.2'   | 2"
      })
  void fehlendesUntWirdImUcmGemeldet(String nachricht, int position) {
    var fehler = fehler(UNB + nachricht.strip());

    assertThat(fehler.grund()).isEqualTo(Grund.UNT_FEHLT);
    assertThat(fehler.ebene()).isEqualTo(EdifactSyntaxFehler.Ebene.UCM);
    assertThat(fehler.contrlCode()).isEqualTo(13);
    assertThat(fehler.nachrichtenreferenz()).contains("1");
    assertThat(fehler.nachrichtenkennung()).contains(Nachrichtenkennung.UTILMD.alsDatenelement());
    assertThat(fehler.segmentposition()).isEqualTo(position);
  }

  @Test
  void leereDatei() {
    var fehler = fehler("");

    assertThat(fehler.grund()).isEqualTo(Grund.UNERWARTETES_ENDE);
    assertThat(fehler.detail()).isEqualTo("UNB fehlt");
  }

  @Test
  void syntaxfehlerInDerNachrichtKenntReferenzUndPosition() {
    var fehler = fehler(UNB + "UNH+9+UTILMD:D:11A:UN:S2.2'BGM+E01'FTX+A?B'UNT+4+9'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.FREIGABE_UNGUELTIG);
    assertThat(fehler.nachrichtenreferenz()).contains("9");
    assertThat(fehler.segmentposition()).isEqualTo(3);
    assertThat(fehler.elementposition()).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNB+UNOB:3+9910000000010:500+9920000000027:500+261123:0815+REF1' | 2 | 1",
        "UNB+UNOC:4+9910000000010:500+9920000000027:500+261123:0815+REF1' | 2 | 2"
      })
  void nurUnocInVersionDrei(String unb, int element, int komponente) {
    var fehler = fehler(unb + UTILMD + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.ZEICHENSATZ_NICHT_UNTERSTUETZT);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 0));
    assertThat(fehler.contrlCode()).isEqualTo(2);
    assertThat(fehler.elementposition()).isEqualTo(element);
    assertThat(fehler.komponentenposition()).isEqualTo(komponente);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNB+UNOC:3+9910000000011:500+9920000000027:500+261123:0815+REF1'      | 3 | 1",
        "UNB+UNOC:3+9910000000010:501+9920000000027:500+261123:0815+REF1'      | 3 | 2",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261323:0815+REF1'      | 5 | 1",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+260231:0815+REF1'      | 5 | 1",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:2400+REF1'      | 5 | 2",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:2415+REF1'      | 5 | 2",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+ref1'      | 6 | 1",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1++++++2' | 12 | 1"
      })
  void ungueltigeWerteImUnb(String unb, int element, int komponente) {
    assertThat(fehler(unb + UTILMD + UNZ).detail()).doesNotContain("261", "REF", "991");
    var fehler = fehler(unb + UTILMD + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(1, 0));
    assertThat(fehler.elementposition()).isEqualTo(element);
    assertThat(fehler.komponentenposition()).isEqualTo(komponente);
    assertThat(fehler.ebene()).isEqualTo(EdifactSyntaxFehler.Ebene.UCI);
    assertThat(fehler.unb()).hasValueSatisfying(roh -> assertThat(roh.tag()).isEqualTo("UNB"));
  }

  @Test
  void unbFehlerTraegtRohesUnbUndAuszugUmDieStelle() {
    var fehler =
        fehler("UNB+UNOC:3+9910000000011:500+9920000000027:500+261123:0815+REF1'" + UTILMD + UNZ);

    assertThat(fehler.auszug()).contains("9910000000011");
    assertThat(fehler.unb().orElseThrow().komponente(1, 0)).isEqualTo("9910000000011");
    assertThat(fehler.unb().orElseThrow().komponente(4, 0)).isEqualTo("REF1");
    assertThat(fehler.getMessage()).doesNotContain("9910000000011");
  }

  @Test
  void fehlerInDerNachrichtTraegtS009UndUnb() {
    var fehler = fehler(UNB + "UNH+3+UTILMD:D:11A:UN:S2.2'BGM+E01'FTX+A?B'UNT+4+3'" + UNZ);

    assertThat(fehler.nachrichtenkennung()).contains(Nachrichtenkennung.UTILMD.alsDatenelement());
    assertThat(fehler.unb()).isPresent();
    assertThat(fehler.ebene()).isEqualTo(EdifactSyntaxFehler.Ebene.UCD);
    assertThat(fehler.contrlCode()).isEqualTo(22);
  }

  @Test
  void sammlerStopptBeiDerBytegrenze() {
    var passt = UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01'UNT+3+1'" + UNZ;
    var zuGross = UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01+DOK1234567890'UNT+3+1'" + UNZ;

    assertThat(alle(leser(zuGross))).hasSize(4);
    assertThat(new Nachrichtensammler(leser(passt), 43).next().segmente()).hasSize(1);
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class, () -> new Nachrichtensammler(leser(zuGross), 43).next());

    assertThat(fehler.grund()).isEqualTo(Grund.NACHRICHT_ZU_GROSS);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(3, 91));
    assertThat(fehler.segmentposition()).isEqualTo(2);
    assertThat(fehler.ebene()).isEqualTo(EdifactSyntaxFehler.Ebene.UCS);
    assertThat(fehler.contrlCode()).isEqualTo(35);
    assertThat(fehler.unb()).isPresent();
  }

  @Test
  void sammelgrenzeMussPositivSein() {
    assertThatThrownBy(() -> new Nachrichtensammler(leser(UNB + UTILMD + UNZ), 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void nachEinemFehlerLiefertDerLeserNichtsMehr() {
    var leser = leser(UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'UNT+9+1'" + UNZ);
    leser.next();

    assertThatThrownBy(leser::next).isInstanceOf(EdifactSyntaxFehler.class);
    assertThatThrownBy(leser::hasNext).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(leser::next).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void sammlerNachEinemFehlerUnbrauchbar() {
    var sammler = new Nachrichtensammler(leser(UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'UNT+9+1'" + UNZ));

    assertThatThrownBy(sammler::next).isInstanceOf(EdifactSyntaxFehler.class);
    assertThatThrownBy(sammler::hasNext).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(sammler::next).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void leseFehlerImUnbSchliesstDenStrom() {
    var geschlossen = new boolean[1];
    var eingabe =
        new InputStream() {
          @Override
          public int read() throws IOException {
            throw new IOException("weg");
          }

          @Override
          public void close() {
            geschlossen[0] = true;
          }
        };

    assertThatThrownBy(() -> new InterchangeLeser(eingabe)).isInstanceOf(EdifactLesefehler.class);
    assertThat(geschlossen[0]).isTrue();
  }

  @Test
  void schliessenSchliesstDenStrom() {
    var geschlossen = new boolean[1];
    var eingabe =
        new ByteArrayInputStream((UNB + UTILMD + UNZ).getBytes(ISO_8859_1)) {
          @Override
          public void close() {
            geschlossen[0] = true;
          }
        };

    new InterchangeLeser(eingabe).close();

    assertThat(geschlossen[0]).isTrue();
  }

  @Test
  void ungueltigesUnbSchliesstDenStrom() {
    var geschlossen = new boolean[1];
    var eingabe =
        new ByteArrayInputStream("UNB+UNOB:3'".getBytes(ISO_8859_1)) {
          @Override
          public void close() {
            geschlossen[0] = true;
          }
        };

    assertThatThrownBy(() -> new InterchangeLeser(eingabe)).isInstanceOf(EdifactSyntaxFehler.class);
    assertThat(geschlossen[0]).isTrue();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNB+UNOC:3+9910000000010+9920000000027:500+261123:0815+REF1' | 3 | 2",
        "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815'  | 6 | 1"
      })
  void fehlendeAngabenImUnb(String unb, int element, int komponente) {
    var fehler = fehler(unb + UTILMD + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(fehler.elementposition()).isEqualTo(element);
    assertThat(fehler.komponentenposition()).isEqualTo(komponente);
  }

  @Test
  void unhOhneAnwendungscode() {
    var fehler = fehler(UNB + "UNH+5+UTILMD:D:11A:UN'UNT+2+5'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(fehler.nachrichtenreferenz()).contains("5");
    assertThat(fehler.segmentposition()).isEqualTo(1);
    assertThat(fehler.elementposition()).isEqualTo(3);
    assertThat(fehler.komponentenposition()).isEqualTo(5);
  }

  @Test
  void unhOhneReferenz() {
    var fehler = fehler(UNB + "UNH++UTILMD:D:11A:UN:S2.2'UNT+2+'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(fehler.nachrichtenreferenz()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNH+123456789012345+UTILMD:D:11A:UN:S2.2'   | 2",
        "UNH+1+UTILMD:D:11A:UN:S2.2++100'            | 5",
        "UNH+1+UTILMD:D:11A:UN:S2.2++1:X'            | 5"
      })
  void ungueltigeWerteImUnh(String unh, int element) {
    var fehler = fehler(UNB + unh.strip() + "UNT+2+1'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.elementposition()).isEqualTo(element);
  }

  @Test
  void unhMitUebermittlungOhneFolgenummer() {
    assertThat(fehler(UNB + "UNH+1+UTILMD:D:11A:UN:S2.2++:C'UNT+2+1'" + UNZ).grund())
        .isEqualTo(Grund.PFLICHTANGABE_FEHLT);
  }

  @Test
  void untMitNichtNumerischemZaehler() {
    var fehler = fehler(UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'UNT+zwei+1'" + UNZ);

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.segmentposition()).isEqualTo(2);
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.komponentenposition()).isEqualTo(1);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(3, 91));
  }

  @Test
  void zuVieleSegmenteInEinerNachricht() {
    var grenzen = new LeseGrenzen(8_192, 99, 99, 10_000, 3, 10);

    assertThat(alle(leser(UNB + UTILMD + UNZ, grenzen))).hasSize(4);
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                alle(
                    leser(
                        UNB + "UNH+1+UTILMD:D:11A:UN:S2.2'BGM+E01'DTM+137'UNT+4+1'" + UNZ,
                        grenzen)));

    assertThat(fehler.grund()).isEqualTo(Grund.ZU_VIELE_SEGMENTE);
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(5);
    assertThat(fehler.segmentposition()).isEqualTo(4);
  }

  @Test
  void zuVieleNachrichten() {
    var grenzen = new LeseGrenzen(8_192, 99, 99, 10_000, 10, 1);

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> alle(leser(UNB + UTILMD + UTILMD.replace("+1'", "+2'") + UNZ, grenzen)));

    assertThat(fehler.grund()).isEqualTo(Grund.ZU_VIELE_NACHRICHTEN);
    assertThat(fehler.fundstelle()).isEqualTo(new Fundstelle(5, 112));
  }

  @Test
  void sammlerLiefertNachrichtenMitAllenSegmenten() {
    var sammler =
        new Nachrichtensammler(
            leser(
                UNB
                    + UTILMD
                    + "UNH+2+APERAK:D:07B:UN:2.2'BGM+313+A1'DTM+137'UNT+4+2'"
                    + "UNZ+2+REF1'"));
    List<Nachrichtenrohling> rohlinge = new ArrayList<>();
    sammler.forEachRemaining(rohlinge::add);

    assertThat(rohlinge).extracting(r -> r.kopf().referenz()).containsExactly("1", "2");
    assertThat(rohlinge.get(1).segmente())
        .extracting(g -> g.segment().tag())
        .containsExactly("BGM", "DTM");
    assertThat(rohlinge.get(1).unh().fundstelle().segmentnummer()).isEqualTo(5);
    assertThat(sammler.hasNext()).isFalse();
    assertThatThrownBy(sammler::next).isInstanceOf(NoSuchElementException.class);
  }

  @Test
  void sammlerLehntLeserMittenInDerNachrichtAb() {
    var leser = leser(UNB + UTILMD + UNZ);
    leser.next();

    assertThatThrownBy(() -> new Nachrichtensammler(leser).hasNext())
        .isInstanceOf(IllegalStateException.class);
  }

  static InterchangeLeser leser(String text) {
    return leser(text, LeseGrenzen.STANDARD);
  }

  static InterchangeLeser leser(String text, LeseGrenzen grenzen) {
    return new InterchangeLeser(new ByteArrayInputStream(text.getBytes(ISO_8859_1)), grenzen);
  }

  static List<Ereignis> alle(InterchangeLeser leser) {
    var ereignisse = new ArrayList<Ereignis>();
    leser.forEachRemaining(ereignisse::add);
    leser.close();
    return ereignisse;
  }

  private static EdifactSyntaxFehler fehler(String text) {
    var fehler = catchThrowableOfType(EdifactSyntaxFehler.class, () -> alle(leser(text)));
    assertThat(fehler).as("Syntaxfehler für %s", text).isNotNull();
    return fehler;
  }
}
