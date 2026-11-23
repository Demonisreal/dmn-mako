package de.dmnsoftware.mako.edifact.internal.domain;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.edifact.testdaten.Segmentbau;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Unb;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EingangsleserTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private final Testkennungen kennungen = new Testkennungen(11);
  private final MarktpartnerId netzbetreiber = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Eingangsnachrichten eingang = new Eingangsnachrichten(kennungen, JETZT);
  private final Testinterchange interchange = new Testinterchange(kennungen, JETZT);

  @Test
  void utilmdErgibtJeVorgangEinenGeschaeftsvorfall() {
    var nachricht =
        new Rohnachricht(
            eingang.gueltig(55002, netzbetreiber, lieferant).kopf(),
            new Segmentbau()
                .segment("BGM+E01+DOK7")
                .segment("IDE+24+V1")
                .segment("RFF+Z13:55002")
                .segment("IDE+24+V2")
                .segment("RFF+Z13:55003")
                .segment("RFF+Z13:55078")
                .segment("IDE+24+V3")
                .segment("IDE+Z01+L1")
                .segmente());

    var gelesen = gelesen(interchange.bytes(netzbetreiber, lieferant, nachricht));

    var ausschnitt = gelesen.nachrichten().getFirst();
    assertThat(ausschnitt.dokumentennummer()).contains("DOK7");
    assertThat(ausschnitt.geschaeftsvorfaelle())
        .containsExactly(
            new GelesenerGeschaeftsvorfall.Vorgang(1, "V1", Optional.of("55002")),
            new GelesenerGeschaeftsvorfall.Vorgang(2, "V2", Optional.of("55003")),
            new GelesenerGeschaeftsvorfall.Vorgang(3, "V3", Optional.empty()));
  }

  @Test
  void msconsIstEinGeschaeftsvorfall() {
    var mscons = eingang.gueltig(13025, netzbetreiber, lieferant);

    var gelesen = gelesen(interchange.bytes(netzbetreiber, lieferant, mscons, mscons));

    assertThat(gelesen.nachrichten())
        .extracting(Nachrichtenausschnitt::position, Nachrichtenausschnitt::geschaeftsvorfaelle)
        .containsExactly(
            tuple(
                1, List.of(new GelesenerGeschaeftsvorfall.GanzeNachricht(1, Optional.of("13025")))),
            tuple(
                2,
                List.of(new GelesenerGeschaeftsvorfall.GanzeNachricht(1, Optional.of("13025")))));
  }

  @Test
  void contrlUndAperakHabenKeinenPruefidentifikator() {
    var nachrichten = new Testnachrichten(JETZT);
    var contrl = nachrichten.bestaetigung("REF1", lieferant, netzbetreiber);

    var gelesen = gelesen(interchange.bytes(netzbetreiber, lieferant, contrl));

    var ausschnitt = gelesen.nachrichten().getFirst();
    assertThat(ausschnitt.kennung()).isEqualTo(Nachrichtenkennung.CONTRL);
    assertThat(ausschnitt.kennungAlsText()).isEqualTo("CONTRL:D:3:UN:2.0b");
    assertThat(ausschnitt.dokumentennummer()).isEmpty();
    assertThat(ausschnitt.geschaeftsvorfaelle())
        .containsExactly(new GelesenerGeschaeftsvorfall.GanzeNachricht(1, Optional.empty()));
  }

  @Test
  void rohdatenSindGenauDerAusschnittVonUnhBisUnt() {
    var bytes =
        mitZeilenumbruechen(
            interchange.bytes(
                netzbetreiber,
                lieferant,
                eingang.gueltig(55005, netzbetreiber, lieferant),
                eingang.gueltig(55006, netzbetreiber, lieferant)));

    var gelesen = gelesen(bytes);

    var text = new String(bytes, ISO_8859_1);
    var erste = new String(gelesen.nachrichten().get(0).rohdaten(), ISO_8859_1);
    var zweite = new String(gelesen.nachrichten().get(1).rohdaten(), ISO_8859_1);
    assertThat(erste).startsWith("UNH+").endsWith("'").contains("'\r\nBGM+");
    assertThat(text).contains(erste + "\r\n" + zweite + "\r\n" + "UNZ");
    assertThat(new String(gelesen.kopfdaten(), ISO_8859_1)).startsWith("UNB+").endsWith("'\r\n");
  }

  @ParameterizedTest
  @ValueSource(ints = {55002, 55010, 13017, 13025})
  void rohlingAusDenGespeichertenTeilenGleichtDemOriginal(int pid) {
    var trennzeichen = new Trennzeichen('#', '*', ',', '!', ' ', '~', true);
    var bytes =
        interchange
            .mitTrennzeichen(trennzeichen)
            .bytes(
                netzbetreiber,
                lieferant,
                eingang.gueltig(55018, netzbetreiber, lieferant),
                eingang.gueltig(pid, netzbetreiber, lieferant));
    var gelesen = gelesen(bytes);
    var ausschnitt = gelesen.nachrichten().get(1);

    var rohling =
        Eingangsleser.rohling(
            gelesen.kopfdaten(), gelesen.kopf().referenz(), ausschnitt.rohdaten());

    var original = rohlinge(bytes)[1];
    assertThat(rohling.trennzeichen()).isEqualTo(trennzeichen);
    assertThat(rohling.kopf()).isEqualTo(original.kopf());
    assertThat(rohling.unb()).isEqualTo(original.unb());
    assertThat(rohling.segmente().stream().map(GelesenesSegment::segment))
        .containsExactlyElementsOf(
            original.segmente().stream().map(GelesenesSegment::segment).toList());
  }

  @Test
  void lastgangMitDezimalkommaKommtAusDenGespeichertenTeilenRichtigZurueck() {
    var komma = Trennzeichen.ausUna(":+,? '");
    var lastgang =
        new Testnachrichten(JETZT)
            .lastgang(
                netzbetreiber,
                lieferant,
                kennungen.malo(),
                JETZT,
                List.of(new BigDecimal("1.250"), new BigDecimal("0.875")));
    var bytes = interchange.mitTrennzeichen(komma).bytes(netzbetreiber, lieferant, lastgang);
    assertThat(new String(bytes, ISO_8859_1)).startsWith("UNA:+,? '").contains("QTY+220:1,250");
    var gelesen = gelesen(bytes);
    var ausschnitt = gelesen.nachrichten().getFirst();

    var rohling =
        Eingangsleser.rohling(
            gelesen.kopfdaten(), gelesen.kopf().referenz(), ausschnitt.rohdaten());

    assertThat(rohling.trennzeichen()).isEqualTo(komma);
    assertThat(new Nachrichtenleser().lesen(rohling)).isEqualTo(lastgang);
  }

  @Test
  void fremderEmpfaengerErgibtUci7() {
    var bytes =
        interchange.bytes(
            netzbetreiber, lieferant, eingang.gueltig(55002, netzbetreiber, lieferant));

    var einlesung =
        Eingangsleser.lesen(bytes, Set.of(kennungen.codenummer().id()), LeseGrenzen.STANDARD);

    assertThat(einlesung)
        .isInstanceOfSatisfying(
            Einlesung.Unlesbar.class,
            unlesbar -> {
              assertThat(unlesbar.unb()).isInstanceOf(Unb.Gelesen.class);
              assertThat(unlesbar.befund())
                  .isEqualTo(
                      new Syntaxbefund(
                          Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty()));
              assertThat(unlesbar.nachrichtentyp()).contains("UTILMD");
            });
  }

  @Test
  void contrlAnEinenFremdenEmpfaengerNenntIhrenTyp() {
    var contrl = new Testnachrichten(JETZT).bestaetigung("REF1", netzbetreiber, lieferant);
    var bytes = interchange.bytes(netzbetreiber, lieferant, contrl);

    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(bytes, Set.of(kennungen.codenummer().id()), LeseGrenzen.STANDARD);

    assertThat(unlesbar.befund().grund()).isEqualTo(Grund.EMPFAENGER_FALSCH);
    assertThat(unlesbar.nachrichtentyp()).contains("CONTRL");
  }

  @Test
  void fremderEmpfaengerOhneNachrichtNenntKeinenTyp() {
    var bytes =
        "UNB+UNOC:3+9900000000003:500+9900000000011:500+261123:0815+REF1'UNZ+0+REF1'"
            .getBytes(ISO_8859_1);

    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(bytes, Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    assertThat(unlesbar.befund().grund()).isEqualTo(Grund.EMPFAENGER_FALSCH);
    assertThat(unlesbar.nachrichtentyp()).isEmpty();
  }

  @Test
  void uciFehlerHinterEinerContrlNenntIhrenTyp() {
    var contrl = new Testnachrichten(JETZT).bestaetigung("REF1", netzbetreiber, lieferant);
    var text =
        new String(interchange.bytes(netzbetreiber, lieferant, contrl), ISO_8859_1)
            .replaceFirst("UNZ\\+1", "UNZ+2");

    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(
                text.getBytes(ISO_8859_1), Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    assertThat(unlesbar.befund().ebene()).isEqualTo(Ebene.UCI);
    assertThat(unlesbar.nachrichtentyp()).contains("CONTRL");
  }

  @Test
  void fehlerImErstenUnhNenntDenTypAusDemFehler() {
    var text =
        new String(
                interchange.bytes(
                    netzbetreiber, lieferant, eingang.gueltig(55037, netzbetreiber, lieferant)),
                ISO_8859_1)
            .replaceFirst(":S2\\.2'", "'");

    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(
                text.getBytes(ISO_8859_1), Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    assertThat(unlesbar.befund().grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(unlesbar.nachrichtentyp()).contains("UTILMD");
  }

  @Test
  void fehlerImUnbNenntKeinenTyp() {
    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(
                "UNB+UNOC:3+9900000000001:500'".getBytes(ISO_8859_1),
                Set.of(lieferant.id()),
                LeseGrenzen.STANDARD);

    assertThat(unlesbar.nachrichtentyp()).isEmpty();
  }

  @Test
  void nachrichtUeberDerSammelgrenzeWirdAbgebrochen() {
    var bau = new Segmentbau().segment("BGM+E01+DOK1");
    var text = "x".repeat(500);
    long segmente = Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT / 510 + 1;
    for (long i = 0; i < segmente; i++) {
      bau.segment("FTX+ACB+++" + text);
    }
    var kopf = eingang.gueltig(55002, netzbetreiber, lieferant).kopf();
    var bytes = interchange.bytes(netzbetreiber, lieferant, new Rohnachricht(kopf, bau.segmente()));

    var einlesung = Eingangsleser.lesen(bytes, Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    assertThat(einlesung).isEqualTo(new Einlesung.Abgebrochen(Abbruchgrund.NACHRICHT_ZU_GROSS));
  }

  @Test
  void nachrichtUnterDerSammelgrenzeWirdGelesenUndAlsRohlingWiederhergestellt() {
    var bau = new Segmentbau().segment("BGM+E01+DOK1");
    var text = "x".repeat(500);
    long segmente = Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT / 510 - 20;
    for (long i = 0; i < segmente; i++) {
      bau.segment("FTX+ACB+++" + text);
    }
    var kopf = eingang.gueltig(55002, netzbetreiber, lieferant).kopf();
    var bytes = interchange.bytes(netzbetreiber, lieferant, new Rohnachricht(kopf, bau.segmente()));

    var gelesen = gelesen(bytes);

    var ausschnitt = gelesen.nachrichten().getFirst();
    assertThat(
            Eingangsleser.rohling(
                    gelesen.kopfdaten(), gelesen.kopf().referenz(), ausschnitt.rohdaten())
                .segmente())
        .hasSize((int) segmente + 1);
  }

  @Test
  void dateiUeberDerGesamtgrenzeIstUnlesbar() {
    var bytes =
        interchange.bytes(
            netzbetreiber, lieferant, eingang.gueltig(13025, netzbetreiber, lieferant));
    var standard = LeseGrenzen.STANDARD;
    var klein =
        new LeseGrenzen(
            standard.segmentlaenge(),
            standard.elementeJeSegment(),
            standard.komponentenJeElement(),
            bytes.length - 1L,
            standard.segmenteJeNachricht(),
            standard.nachrichtenJeInterchange());

    var unlesbar = (Einlesung.Unlesbar) Eingangsleser.lesen(bytes, Set.of(lieferant.id()), klein);

    assertThat(unlesbar.befund().grund()).isEqualTo(Grund.DATEI_ZU_GROSS);
    assertThat(unlesbar.nachrichtentyp()).contains("MSCONS");
  }

  @Test
  void fehlerInDerNachrichtTraegtDenNachrichtenbezug() {
    var text =
        new String(
                interchange.bytes(
                    netzbetreiber, lieferant, eingang.gueltig(55037, netzbetreiber, lieferant)),
                ISO_8859_1)
            .replaceFirst("UNT\\+[0-9]+", "UNT+99");

    var einlesung =
        Eingangsleser.lesen(
            text.getBytes(ISO_8859_1), Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    var unlesbar = (Einlesung.Unlesbar) einlesung;
    assertThat(unlesbar.unb()).isInstanceOf(Unb.Gelesen.class);
    assertThat(unlesbar.befund().grund()).isEqualTo(Grund.ZAEHLER_FALSCH);
    assertThat(unlesbar.befund().ebene()).isEqualTo(Ebene.UCM);
    assertThat(unlesbar.befund().segment()).isEqualTo("UNT");
    assertThat(unlesbar.befund().nachricht())
        .hasValueSatisfying(bezug -> {
          assertThat(bezug.kennung())
              .isEqualTo(Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2"));
          assertThat(bezug.segmentposition()).isGreaterThan(1);
        });
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "UNB+UNOC:3+9900000000001:500+9900000000002:500+261123:0815+REF1'UNH+1'   | roh",
        "UNB+UNOC:3+990000000000:500+9900000000002:500+261123:0815+REF1'           | unbrauchbar",
        "UNB+UNOC:3+9900000000001:500+9900000000002:500+261123:0815'               | unbrauchbar",
        "UNB+UNOC:3+9900000000001:500+9900000000002:500+261123:0815+REF012345678901' | unbrauchbar",
        "UNB+UNOC:3+9900000000001:500++261123:0815+REF1'                           | unbrauchbar",
        "UNH+1+UTILMD:D:11A:UN:S2.2'                                                | unbrauchbar",
        "UNB+UNOC:3+9900000000001:500+9900000000002:500+261123:0815+REF1+++++++5' | roh"
      })
  void kaputtesUnbIstRohOderUnbrauchbar(String datei, String art) {
    var einlesung =
        Eingangsleser.lesen(
            datei.strip().getBytes(ISO_8859_1), Set.of("9900000000002"), LeseGrenzen.STANDARD);

    var unlesbar = (Einlesung.Unlesbar) einlesung;
    assertThat(unlesbar.unb())
        .isInstanceOf(art.equals("roh") ? Unb.Roh.class : Unb.Unbrauchbar.class);
    assertThat(unlesbar.befund().ebene()).isEqualTo(Ebene.UCI);
    assertThat(unlesbar.befund().nachricht()).isEmpty();
  }

  @Test
  void syntaxfehlerHinterDemUnbBleibtAufEbeneUci() {
    var text =
        new String(
                interchange.bytes(
                    netzbetreiber, lieferant, eingang.gueltig(55036, netzbetreiber, lieferant)),
                ISO_8859_1)
            .replaceFirst("UNZ\\+1", "UNZ+2");

    var unlesbar =
        (Einlesung.Unlesbar)
            Eingangsleser.lesen(
                text.getBytes(ISO_8859_1), Set.of(lieferant.id()), LeseGrenzen.STANDARD);

    assertThat(unlesbar.unb()).isInstanceOf(Unb.Gelesen.class);
    assertThat(unlesbar.befund())
        .extracting(Syntaxbefund::grund, Syntaxbefund::ebene)
        .containsExactly(Grund.ZAEHLER_FALSCH, Ebene.UCI);
  }

  @Test
  void unterbrechungBrichtDasLesenAb() throws InterruptedException {
    var bytes =
        interchange.bytes(
            netzbetreiber, lieferant, eingang.gueltig(13025, netzbetreiber, lieferant));
    var ergebnis = new Einlesung[1];
    var lauf =
        Thread.ofVirtual()
            .unstarted(() -> {
              Thread.currentThread().interrupt();
              ergebnis[0] =
                  Eingangsleser.lesen(bytes, Set.of(lieferant.id()), LeseGrenzen.STANDARD);
            });

    lauf.start();
    lauf.join();

    assertThat(ergebnis[0]).isEqualTo(new Einlesung.Abgebrochen(Abbruchgrund.LESEN_FEHLGESCHLAGEN));
  }

  private Einlesung.Gelesen gelesen(byte[] bytes) {
    return (Einlesung.Gelesen)
        Eingangsleser.lesen(bytes, Set.of(lieferant.id()), LeseGrenzen.STANDARD);
  }

  private static byte[] mitZeilenumbruechen(byte[] bytes) {
    return new String(bytes, ISO_8859_1).replace("'", "'\r\n").getBytes(ISO_8859_1);
  }

  private static Nachrichtenrohling[] rohlinge(byte[] bytes) {
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var sammler = new Nachrichtensammler(leser);
      return new Nachrichtenrohling[] {sammler.next(), sammler.next()};
    }
  }
}
