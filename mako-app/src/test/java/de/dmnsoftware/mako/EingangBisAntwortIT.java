package de.dmnsoftware.mako;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.PruefungFehlgeschlagen;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import de.dmnsoftware.mako.transport.internal.application.Annahme;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@MakoIT
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=9900000000011",
      "mako.mandanten[0].marktpartner-ids[0]=9900000000011"
    })
class EingangBisAntwortIT {

  private static final Instant JETZT = Instant.parse("2026-10-05T09:16:00Z");
  private static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  private static final MarktpartnerId PARTNER =
      new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  private static final String FREMDER_PARTNER = "9900000000037";
  private static final Queue<Object> EREIGNISSE = new ConcurrentLinkedQueue<>();

  private final DateiAnnehmen annehmen;
  private final Formatversionswahl wahl;
  private final LieferbeginnAnlegen lieferbeginn;
  private final Marktlokationen marktlokationen;
  private final Belieferungen belieferungen;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;

  @Autowired
  EingangBisAntwortIT(
      DateiAnnehmen annehmen,
      Formatversionswahl wahl,
      LieferbeginnAnlegen lieferbeginn,
      Marktlokationen marktlokationen,
      Belieferungen belieferungen,
      TransactionTemplate transaktion,
      JdbcClient jdbc) {
    this.annehmen = annehmen;
    this.wahl = wahl;
    this.lieferbeginn = lieferbeginn;
    this.marktlokationen = marktlokationen;
    this.belieferungen = belieferungen;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
  }

  @TestConfiguration
  static class Umgebung {

    @Bean
    @Primary
    Clock festeUhr() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }

    @Bean
    Mitschrift mitschrift() {
      return new Mitschrift();
    }
  }

  static class Mitschrift {

    @EventListener
    void klaerung(PruefungFehlgeschlagen ereignis) {
      EREIGNISSE.add(ereignis);
    }

    @EventListener
    void geprueft(NachrichtGeprueft ereignis) {
      EREIGNISSE.add(ereignis);
    }
  }

  record Antwortdatei(
      Interchangekopf kopf, List<Nachrichtenkennung> kennungen, List<Nachricht> nachrichten) {

    List<Aperak> aperaks() {
      return nachrichten.stream().map(Aperak.class::cast).toList();
    }

    Contrl contrl() {
      assertThat(nachrichten).singleElement().isInstanceOf(Contrl.class);
      return (Contrl) nachrichten.getFirst();
    }
  }

  @BeforeEach
  void mitschriftLeeren() {
    EREIGNISSE.clear();
  }

  @Test
  void gueltigeUtilmdErgibtEine312MitFrist() {
    eingang(text(55078));

    var datei = einzige(antworten());
    assertThat(datei.kopf().absender()).isEqualTo(WIR);
    assertThat(datei.kopf().empfaenger()).isEqualTo(PARTNER);
    assertThat(datei.aperaks())
        .singleElement()
        .satisfies(aperak -> {
          assertThat(aperak.dokumentenname()).isEqualTo("312");
          assertThat(aperak.bezugVorgang()).contains("V55078");
          assertThat(aperak.bezugDatenaustausch()).isEqualTo("MK55078");
        });
    pruefeS009(datei, "APERAK");
    assertThat(fristen()).containsExactly("APERAK_312 " + JETZT.plus(Duration.ofMinutes(45)));
    assertThat(ergebnisse()).containsOnly("VERARBEITBAR");
  }

  @Test
  void zweiFehlerhafteVonDreiVorgaengenErgebenEine313UndEine312() {
    var text = text(55078);
    var kopf = text.substring(0, text.indexOf("IDE+"));
    var vorgang = text.substring(text.indexOf("IDE+"), text.indexOf("UNT+"));
    var ohneBeginn = vorgang.replace("DTM+92:202610312300?+00:303'\n", "");
    eingang(
        kopf
            + vorgang.replace("V55078", "V1")
            + ohneBeginn.replace("V55078", "V2")
            + ohneBeginn.replace("V55078", "V3")
            + "UNT+0+1'\nUNZ+1+MK55078'\n");

    var dateien = antworten();
    assertThat(dateien).hasSize(2);
    var fehler = mitDokumentenname(dateien, "313");
    assertThat(fehler.aperaks())
        .singleElement()
        .satisfies(aperak ->
            assertThat(aperak.anwendungsfehler())
                .extracting(anwendungsfehler ->
                    anwendungsfehler.fehlercode()
                        + " "
                        + anwendungsfehler.vorgangsnummer().orElseThrow())
                .containsExactly("Z29 V2", "Z29 V3"));
    var anerkennung = mitDokumentenname(dateien, "312");
    assertThat(anerkennung.aperaks())
        .singleElement()
        .satisfies(aperak -> assertThat(aperak.bezugVorgang()).contains("V1"));
    pruefeS009(fehler, "APERAK");
    assertThat(fristen())
        .containsExactlyInAnyOrder(
            "APERAK_312 " + JETZT.plus(Duration.ofMinutes(45)),
            "APERAK_313 " + JETZT.plus(Duration.ofMinutes(45)),
            "APERAK_313 " + JETZT.plus(Duration.ofMinutes(45)));
  }

  @Test
  void fehlendeMussangabeErgibtZ29MitFehlerort() {
    eingang(text(55078).replace("DTM+92:202610312300?+00:303'\n", ""));

    var fehler = einzige(antworten()).aperaks().getFirst().anwendungsfehler();
    assertThat(fehler)
        .singleElement()
        .satisfies(anwendungsfehler -> {
          assertThat(anwendungsfehler.fehlercode()).isEqualTo("Z29");
          assertThat(anwendungsfehler.vorgangsnummer()).contains("V55078");
          assertThat(anwendungsfehler.fehlerort()).containsExactly("Beginn zum");
        });
  }

  @Test
  void kontrollzaehlerFalschErgibtEineContrl() {
    roh(text(55078).replace("UNT+23+1'", "UNT+22+1'").getBytes(ISO_8859_1));

    var datei = einzige(antworten());
    var contrl = datei.contrl();
    assertThat(contrl.antwort().datenaustauschreferenz()).isEqualTo("MK55078");
    assertThat(contrl.nachrichten())
        .singleElement()
        .satisfies(antwort -> assertThat(antwort.nachrichtenreferenz()).isEqualTo("1"));
    pruefeS009(datei, "CONTRL");
    assertThat(fristen()).containsExactly("CONTRL " + JETZT.plus(Duration.ofMinutes(15)));
  }

  @Test
  void unbekanntePidErgibtEineContrl() {
    eingang(text(55002).replace("RFF+Z13:55002", "RFF+Z13:99999"));

    var antwort = einzige(antworten()).contrl().nachrichten().getFirst();
    assertThat(antwort.segmentfehler().getFirst().elementfehler().getFirst().fehlercode())
        .isEqualTo(12);
  }

  @Test
  void gleicheDateiZweimalErgibtNichts() {
    var text = text(55078);
    eingang(text);
    assertThat(annehmen.annehmen(WIR.id(), text.getBytes(ISO_8859_1), "test"))
        .isInstanceOf(Annahme.Doppelt.class);
    ruhe();

    assertThat(antworten()).hasSize(1);
  }

  @Test
  void gleicheReferenzMitAnderemInhaltErgibtUci26() {
    eingang(text(55078));
    eingang(text(55078).replace("D55078", "D55079"));

    var dateien = antworten();
    assertThat(dateien).hasSize(2);
    var contrl =
        dateien.stream()
            .filter(datei -> datei.nachrichten().getFirst() instanceof Contrl)
            .findFirst()
            .orElseThrow()
            .contrl();
    assertThat(contrl.antwort().fehlercode()).hasValue(26);
    assertThat(contrl.antwort().aktion()).isEqualTo(Contrl.Aktion.ZURUECKGEWIESEN);
    assertThat(fristen())
        .containsExactlyInAnyOrder(
            "APERAK_312 " + JETZT.plus(Duration.ofMinutes(45)),
            "CONTRL " + JETZT.plus(Duration.ofMinutes(15)));
  }

  @Test
  void falscherEmpfaengerErgibtUci7() {
    eingang(text(55078).replace("+9900000000011:500+", "+9900000000045:500+"));

    var datei = einzige(antworten());
    assertThat(datei.kopf().absender()).isEqualTo(WIR);
    assertThat(datei.kopf().empfaenger()).isEqualTo(PARTNER);
    var contrl = datei.contrl();
    assertThat(contrl.antwort().fehlercode()).hasValue(7);
    assertThat(contrl.antwort().absender())
        .isEqualTo(new Contrl.Partnerangabe("9900000000029", "500"));
    assertThat(contrl.antwort().empfaenger())
        .isEqualTo(new Contrl.Partnerangabe("9900000000045", "500"));
  }

  @Test
  void unbrauchbarerUnbErgibtKeineContrlSondernKlaerung() {
    eingang(text(55078).replace("+261005:0915+MK55078'", "+261005:0915'"));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.UNB_UNBRAUCHBAR);
  }

  @Test
  void eingehendeContrlBekommtNieEineAntwort() {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("MK1", WIR, PARTNER);
    var datei =
        new Testinterchange(new Testkennungen(3), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, bestaetigung);
    roh(datei);
    var kaputt =
        new Testinterchange(new Testkennungen(4), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, bestaetigung);
    roh(
        new String(kaputt, ISO_8859_1)
            .replaceFirst("UNT\\+[0-9]+\\+", "UNT+9+")
            .getBytes(ISO_8859_1));

    assertThat(antworten()).isEmpty();
    assertThat(EREIGNISSE).filteredOn(NachrichtGeprueft.class::isInstance).hasSize(1);
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void eingehendeContrlMitZurueckweisungIstKlaerfallOhneAntwort() {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("MK1", WIR, PARTNER);
    var abgelehnt =
        new Contrl(
            bestaetigung.kopf(),
            new Contrl.Uebertragungsdateiantwort(
                "MK1",
                bestaetigung.antwort().absender(),
                bestaetigung.antwort().empfaenger(),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.of(7),
                Optional.empty(),
                Optional.empty()),
            List.of());
    roh(
        new Testinterchange(new Testkennungen(5), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, abgelehnt));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.CONTRL_MIT_FEHLER);
    assertThat(fristen()).containsExactly("KLAERUNG " + JETZT.plus(Duration.ofHours(6)));
  }

  @Test
  void contrlAnEineFremdeIdBekommtKeineAntwort() {
    var fremd = new MarktpartnerId("9900000000045", Vergabestelle.BDEW);
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("MK1", fremd, PARTNER);
    roh(
        new Testinterchange(new Testkennungen(8), JETZT.minusSeconds(60))
            .bytes(PARTNER, fremd, bestaetigung));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void zuGrosseNachrichtIstKlaerfall() {
    var text = text(55078);
    var fuellung = ("FTX+ACB+++" + "X".repeat(500) + "'\n").repeat(9_000);
    eingang(text.replace("UNT+", fuellung + "UNT+"));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.NACHRICHT_ZU_GROSS);
    assertThat(fristen()).containsExactly("KLAERUNG " + JETZT.plus(Duration.ofMinutes(15)));
  }

  @Test
  void eingehendeContrlAlsDubletteBekommtKeineAntwort() {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("MK1", WIR, PARTNER);
    var andere = new Testnachrichten(JETZT).bestaetigung("MK2", WIR, PARTNER);
    var kennungen = 6;
    roh(
        new Testinterchange(new Testkennungen(kennungen), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, bestaetigung));
    roh(
        new Testinterchange(new Testkennungen(kennungen), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, andere));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void negativesZeitintervallErgibtZ34() {
    eingang(text(13018).replace("DTM+164:202609302215?+00:303'", "DTM+164:202609302200?+00:303'"));

    var fehler = einzige(antworten()).aperaks().getFirst().anwendungsfehler();
    assertThat(fehler)
        .hasSize(2)
        .allSatisfy(anwendungsfehler -> {
          assertThat(anwendungsfehler.fehlercode()).isEqualTo("Z34");
          assertThat(anwendungsfehler.fehlerort()).isEmpty();
          assertThat(anwendungsfehler.information())
              .containsExactly("DTM+163:202609302200?+00:303'", "DTM+164:202609302200?+00:303'");
        });
  }

  @Test
  void fehlenderPruefidentifikatorErgibtUcs13() {
    eingang(text(55002).replace("RFF+Z13:55002'\n", ""));

    assertThat(einzige(antworten()).contrl().nachrichten().getFirst().segmentfehler())
        .anySatisfy(fehler -> assertThat(fehler.fehlercode()).hasValue(13));
  }

  @Test
  void msconsOhnePruefidentifikatorErgibtUcs13() {
    eingang(mscons(text(13017).replace("RFF+Z13:13017'\n", "")));

    assertThat(klaerungen()).isEmpty();
    assertThat(einzige(antworten()).contrl().nachrichten())
        .singleElement()
        .satisfies(antwort -> {
          assertThat(antwort.nachrichtenreferenz()).isEqualTo("3");
          assertThat(antwort.segmentfehler())
              .anySatisfy(fehler -> assertThat(fehler.fehlercode()).hasValue(13));
        });
  }

  @Test
  void eingehendeAperakBekommtKeineAntwort() {
    var nachrichten = new Testnachrichten(JETZT.minusSeconds(60));
    var anmeldung = nachrichten.anmeldung(WIR, PARTNER, MaloId.mitPruefziffer("5123869678"), JETZT);
    var aperak =
        nachrichten.fehlermeldung(anmeldung, "REF1", JETZT.minusSeconds(60), PARTNER, WIR, "Z29");
    roh(
        new Testinterchange(new Testkennungen(7), JETZT.minusSeconds(60))
            .bytes(PARTNER, WIR, aperak));

    assertThat(antworten()).isEmpty();
    assertThat(EREIGNISSE)
        .filteredOn(NachrichtGeprueft.class::isInstance)
        .singleElement()
        .satisfies(
            ereignis -> assertThat(((NachrichtGeprueft) ereignis).typ()).isEqualTo("APERAK"));
  }

  @Test
  void zweiUtilmdInEinerDateiErgebenKeineContrlSondernKlaerung() {
    var text = text(55078);
    var nachricht = text.substring(text.indexOf("UNH+"), text.indexOf("UNZ+"));
    eingang(
        text.substring(0, text.indexOf("UNH+"))
            + nachricht
            + nachricht.replace("UNH+1+", "UNH+2+").replace("UNT+23+1'", "UNT+23+2'")
            + "UNZ+2+MK55078'\n");

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.HUELLREGEL_VERLETZT);
  }

  @Test
  void unbekannteFormatversionErgibtUcm12() {
    eingang(text(55002).replace("UTILMD:D:11A:UN:S2.2", "UTILMD:D:11A:UN:S9.8"));

    assertThat(einzige(antworten()).contrl().nachrichten().getFirst().fehlercode()).hasValue(12);
  }

  @Test
  void pidNichtAnUnsErgibtZ31() {
    eingang(text(55002).replace("RFF+Z13:55002", "RFF+Z13:55001"));

    assertThat(einzige(antworten()).aperaks().getFirst().anwendungsfehler())
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z31");
          assertThat(fehler.vorgangsnummer()).contains("V55002");
        });
  }

  @Test
  void bestaetigungOhneEigenenVorgangErgibtZ33() {
    eingang(text(55002));

    assertThat(einzige(antworten()).aperaks().getFirst().anwendungsfehler())
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z33");
          assertThat(fehler.vorgangsnummer()).contains("V55002");
        });
  }

  @Test
  void bestaetigungZurEigenenAnmeldungOrdnetDieMarktlokationZu() {
    var vorgang =
        Mandantenkontext.mit(
            WIR.id(),
            () ->
                lieferbeginn.anlegen(
                    new Anmeldung(
                        "51238696781",
                        PARTNER.id(),
                        LocalDate.of(2026, 11, 1),
                        Wechselgrund.WECHSEL,
                        Kundenart.HAUSHALT,
                        "K1",
                        Testnachrichten.KUNDE,
                        Testnachrichten.ANSCHRIFT,
                        Optional.empty(),
                        Testnachrichten.BILANZKREIS)));
    var nummer =
        jdbc.sql("select vorgangsnummer from prozesse.vorgang where id = :id")
            .param("id", vorgang)
            .query(String.class)
            .single();

    eingang(text(55002).replace("RFF+TN:A55001", "RFF+TN:" + nummer));

    assertThat(antworten())
        .filteredOn(datei -> datei.nachrichten().getFirst() instanceof Aperak)
        .singleElement()
        .satisfies(
            datei -> assertThat(datei.aperaks().getFirst().dokumentenname()).isEqualTo("312"));
    assertThat(
            jdbc.sql("select status from prozesse.vorgang where id = :id")
                .param("id", vorgang)
                .query(String.class)
                .single())
        .isEqualTo("ZUGEORDNET");
  }

  @Test
  void beendigungsanfrageEinesFremdenPartnersErgibtZ17UndKlaerfall() {
    beliefert();

    eingang(vonFremdemPartner(text(55010)));

    assertThat(einzige(antworten()).aperaks().getFirst().anwendungsfehler())
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z17");
          assertThat(fehler.vorgangsnummer()).contains("V55010");
        });
    assertThat(lieferenden()).isEmpty();
    assertThat(
            jdbc.sql("select ursache || ' ' || prioritaet from klaerfall.klaerfall")
                .query(String.class)
                .list())
        .containsExactly("ABSENDER_NICHT_NETZBETREIBER HOCH");
  }

  @Test
  void doppelteVorgangsnummerUmgehtDieNetzbetreiberpruefungNicht() {
    beliefert("51238696781", FREMDER_PARTNER);
    var eigene = new Testkennungen(77).malo().id();
    beliefert(eigene, PARTNER.id());
    var anfrage = text(55010);
    var vorgang = anfrage.substring(anfrage.indexOf("IDE+24"), anfrage.indexOf("UNT+"));

    eingang(
        anfrage.replace(
            vorgang, vorgang + vorgang.replace("LOC+Z16+51238696781", "LOC+Z16+" + eigene)));

    assertThat(lieferendenZu("51238696781")).isEmpty();
    assertThat(jdbc.sql("select ursache from klaerfall.klaerfall").query(String.class).list())
        .containsExactly("VORGANGSNUMMER_DOPPELT", "VORGANGSNUMMER_DOPPELT");

    eingang(text(55037));

    assertThat(lieferendenZu("51238696781")).isEmpty();
  }

  @Test
  void abmeldungEinesFremdenPartnersNachEchterAnfrageErgibtZ33() {
    beliefert();
    eingang(text(55010));
    assertThat(lieferenden()).containsExactly("ANTWORT_OFFEN");

    eingang(vonFremdemPartner(text(55037)));

    assertThat(antworten())
        .flatExtracting(Antwortdatei::nachrichten)
        .filteredOn(Aperak.class::isInstance)
        .map(Aperak.class::cast)
        .flatExtracting(Aperak::anwendungsfehler)
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z33");
          assertThat(fehler.vorgangsnummer()).contains("V55037");
        });
    assertThat(lieferenden()).containsExactly("ANTWORT_OFFEN");
  }

  @Test
  void abmeldungWirdMitDemAbsenderAusDemUnbVerarbeitetWieGeprueft() {
    beliefert();
    eingang(text(55010));

    eingang(text(55037).replace("NAD+MS+9900000000029", "NAD+MS+" + FREMDER_PARTNER));

    assertThat(lieferenden()).containsExactly("ENDE_ANGEKUENDIGT");
  }

  @Test
  void lieferantenPidOhneSchabloneErgibtKeineAntwort() {
    var ohneSchablone =
        wahl.gueltig(JETZT).orElseThrow().pruefidentifikatoren().angaben().stream()
            .filter(angabe ->
                angabe.typ().equals("UTILMD")
                    && angabe.empfaengerLieferant()
                    && !angabe.schablone())
            .findFirst()
            .orElseThrow();

    eingang(text(55002).replace("RFF+Z13:55002", "RFF+Z13:" + ohneSchablone.pid().alsText()));

    assertThat(antworten()).isEmpty();
    assertThat(EREIGNISSE)
        .filteredOn(PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung.class::isInstance)
        .hasSize(1);
  }

  @Test
  void kopffehlerErgibtEine313OhneVorgang() {
    eingang(text(55078).replace("DTM+137:202610050915?+00", "DTM+137:202610050915?+01"));

    var aperak = einzige(antworten()).aperaks().getFirst();
    assertThat(aperak.dokumentenname()).isEqualTo("313");
    assertThat(aperak.bezugVorgang()).isEmpty();
    assertThat(aperak.anwendungsfehler())
        .isNotEmpty()
        .allSatisfy(fehler -> assertThat(fehler.vorgangsnummer()).isEmpty());
  }

  @Test
  void gueltigeMsconsErgibtEine312BisZumNaechstenWerktag() {
    eingang(text(13017));

    var datei = einzige(antworten());
    assertThat(datei.aperaks())
        .singleElement()
        .satisfies(aperak -> {
          assertThat(aperak.dokumentenname()).isEqualTo("312");
          assertThat(aperak.bezugVorgang()).isEmpty();
        });
    assertThat(fristen()).containsExactly("APERAK_312 2026-10-06T10:00:00Z");
  }

  @Test
  void lastgangMitEigenemUnaUndDezimalkommaIstFehlerfrei() {
    var text = text(13018);
    assertThat(text).contains("QTY+220:1.5'");

    eingang("UNA:+,? '\n" + text.replace("QTY+220:1.5'", "QTY+220:1,5'"));

    var datei = einzige(antworten());
    assertThat(datei.aperaks())
        .singleElement()
        .satisfies(aperak -> {
          assertThat(aperak.dokumentenname()).isEqualTo("312");
          assertThat(aperak.anwendungsfehler()).isEmpty();
        });
    assertThat(ergebnisse()).containsOnly("VERARBEITBAR");
  }

  @Test
  void msconsMitFehlerInDerDrittenNachrichtErgibt313Und312() {
    eingang(mscons(text(13017).replace("DTM+7:202609302200?+00:303'\n", "")));

    var dateien = antworten();
    assertThat(dateien).hasSize(2);
    assertThat(mitDokumentenname(dateien, "313").aperaks().getFirst().anwendungsfehler())
        .isNotEmpty()
        .allSatisfy(fehler -> {
          assertThat(fehler.nachrichtenreferenz()).isEqualTo("3");
          assertThat(fehler.vorgangsnummer()).isEmpty();
        });
    assertThat(mitDokumentenname(dateien, "312").aperaks()).hasSize(2);
  }

  @Test
  void msconsMitSyntaxfehlerInDerDrittenNachrichtErgibtEineContrl() {
    eingang(mscons(text(13017).replace("UNS+D'\n", "")));

    assertThat(einzige(antworten()).contrl().nachrichten())
        .singleElement()
        .satisfies(antwort -> assertThat(antwort.nachrichtenreferenz()).isEqualTo("3"));
  }

  @Test
  void msconsMitVerschiedenenPidsErgibtKeineContrlSondernKlaerung() {
    eingang(mscons(text(13017).replace("RFF+Z13:13017", "RFF+Z13:13025")));

    assertThat(antworten()).isEmpty();
    assertThat(klaerungen()).containsExactly(Klaerungsgrund.HUELLREGEL_VERLETZT);
  }

  private String mscons(String dritte) {
    var gut = text(13017);
    var kopf = gut.substring(0, gut.indexOf("UNH+"));
    var nachricht = gut.substring(gut.indexOf("UNH+"), gut.indexOf("UNZ+"));
    var fehlerhaft = dritte.substring(dritte.indexOf("UNH+"), dritte.indexOf("UNZ+"));
    return kopf
        + nachricht
        + nachricht.replace("UNH+1+", "UNH+2+").replace("D13017", "D13018")
        + fehlerhaft.replace("UNH+1+", "UNH+3+").replace("D13017", "D13019")
        + "UNZ+3+MK13017'\n";
  }

  private void beliefert() {
    beliefert("51238696781", PARTNER.id());
  }

  private void beliefert(String malo, String netzbetreiber) {
    Mandantenkontext.mit(
        WIR.id(),
        () ->
            transaktion.executeWithoutResult(_ -> {
              var marktlokation = marktlokationen.anlegen(malo, netzbetreiber);
              belieferungen.anlegen(
                  marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());
            }));
  }

  private static String vonFremdemPartner(String text) {
    return text.replace("UNB+UNOC:3+9900000000029:500", "UNB+UNOC:3+" + FREMDER_PARTNER + ":500")
        .replace("NAD+MS+9900000000029", "NAD+MS+" + FREMDER_PARTNER);
  }

  private List<String> lieferendenZu(String malo) {
    return jdbc.sql(
            """
            select v.status from prozesse.vorgang v
            join prozesse.marktlokation m on m.id = v.marktlokation_id
            where v.art = 'LIEFERENDE' and m.malo_id = :malo
            """)
        .param("malo", malo)
        .query(String.class)
        .list();
  }

  private List<String> lieferenden() {
    return jdbc.sql("select status from prozesse.vorgang where art = 'LIEFERENDE'")
        .query(String.class)
        .list();
  }

  private void eingang(String text) {
    roh(zaehlerSetzen(text).getBytes(ISO_8859_1));
  }

  private void roh(byte[] inhalt) {
    assertThat(annehmen.annehmen(WIR.id(), inhalt, "test")).isInstanceOf(Annahme.Angenommen.class);
    ruhe();
  }

  private static String zaehlerSetzen(String text) {
    var zeilen = text.lines().toList();
    var neu = new ArrayList<String>();
    int anzahl = 0;
    String referenz = "";
    for (var zeile : zeilen) {
      if (zeile.startsWith("UNH+")) {
        anzahl = 0;
        referenz = zeile.substring(4, zeile.indexOf('+', 4));
      }
      anzahl++;
      if (zeile.startsWith("UNT+")) {
        neu.add("UNT+" + anzahl + "+" + referenz + "'");
      } else {
        neu.add(zeile);
      }
    }
    return neu.stream().collect(Collectors.joining("\n", "", "\n"));
  }

  private void ruhe() {
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() ->
            jdbc.sql(
                        "select count(*) from ereignisse.event_publication where completion_date is null")
                    .query(Long.class)
                    .single()
                == 0);
  }

  private List<Antwortdatei> antworten() {
    return jdbc
        .sql("select inhalt from transport.ausgang order by erzeugt_um, dateiname")
        .query(byte[].class)
        .list()
        .stream()
        .map(EingangBisAntwortIT::lies)
        .toList();
  }

  private static Antwortdatei lies(byte[] inhalt) {
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(inhalt))) {
      var sammler = new Nachrichtensammler(leser);
      var nachrichtenleser = new Nachrichtenleser();
      List<Nachrichtenkennung> kennungen = new ArrayList<>();
      List<Nachricht> nachrichten = new ArrayList<>();
      while (sammler.hasNext()) {
        var rohling = sammler.next();
        kennungen.add(rohling.kopf().kennung());
        nachrichten.add(nachrichtenleser.lesen(rohling));
      }
      return new Antwortdatei(leser.kopf(), kennungen, nachrichten);
    }
  }

  private void pruefeS009(Antwortdatei datei, String typ) {
    assertThat(datei.kennungen())
        .containsOnly(wahl.gueltig(JETZT).orElseThrow().kennungen().get(typ));
  }

  private List<String> fristen() {
    return jdbc.sql(
            "select art || ' ' || to_char(faellig_bis at time zone 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"') from pruefung.antwort")
        .query(String.class)
        .list();
  }

  private List<String> ergebnisse() {
    return jdbc.sql("select ergebnis from pruefung.pruefergebnis").query(String.class).list();
  }

  private static List<Klaerungsgrund> klaerungen() {
    return EREIGNISSE.stream()
        .filter(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class::isInstance)
        .map(ereignis -> ((PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung) ereignis).grund())
        .toList();
  }

  private static Antwortdatei einzige(List<Antwortdatei> dateien) {
    assertThat(dateien).hasSize(1);
    return dateien.getFirst();
  }

  private static Antwortdatei mitDokumentenname(List<Antwortdatei> dateien, String name) {
    return dateien.stream()
        .filter(datei ->
            datei.nachrichten().getFirst() instanceof Aperak aperak
                && aperak.dokumentenname().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static String text(int pid) {
    try (var datei =
        EingangBisAntwortIT.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi")) {
      return new String(datei.readAllBytes(), ISO_8859_1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
