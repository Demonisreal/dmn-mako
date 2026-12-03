package de.dmnsoftware.mako.edifact;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.edifact.internal.application.Interchanges;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import de.dmnsoftware.mako.transport.internal.application.Annahme;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.AssertablePublishedEvents;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=demo",
      "mako.mandanten[0].marktpartner-ids[0]=" + InterchangeIT.LIEFERANT_ID
    })
class InterchangeIT {

  static final String LIEFERANT_ID = "9900000000003";

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final AtomicLong SAATEN = new AtomicLong(20261123);
  private static final MarktpartnerId LIEFERANT =
      new MarktpartnerId(LIEFERANT_ID, Vergabestelle.BDEW);

  private final DateiAnnehmen annehmen;
  private final Nachrichten nachrichten;
  private final Interchanges interchanges;
  private final JdbcClient jdbc;
  private final Testkennungen kennungen = new Testkennungen(SAATEN.incrementAndGet());
  private final MarktpartnerId netzbetreiber = kennungen.codenummer();
  private final Eingangsnachrichten eingang = new Eingangsnachrichten(kennungen, JETZT);

  @Autowired
  InterchangeIT(
      DateiAnnehmen annehmen, Nachrichten nachrichten, Interchanges interchanges, JdbcClient jdbc) {
    this.annehmen = annehmen;
    this.nachrichten = nachrichten;
    this.interchanges = interchanges;
    this.jdbc = jdbc;
  }

  @Test
  void eingangWirdEingelesenUndGespeichert(Scenario scenario) {
    var utilmd = eingang.gueltig(55002, netzbetreiber, LIEFERANT);
    var datei = new Testinterchange(kennungen, JETZT).bytes(netzbetreiber, LIEFERANT, utilmd);

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeGelesen.class)
        .matching(gelesen -> gelesen.unb().kopf().absender().equals(netzbetreiber))
        .toArriveAndVerify((gelesen, eingangId) -> {
          assertThat(gelesen.eingang()).isEqualTo(eingangId);
          assertThat(gelesen.dublette()).isFalse();
          var nachricht = gelesen.nachrichten().getFirst();
          assertThat(nachricht.kennung()).isEqualTo(Nachrichtenkennung.UTILMD);
          assertThat(nachricht.referenz()).isEqualTo(utilmd.kopf().referenz());
          assertThat(nachricht.geschaeftsvorfaelle())
              .singleElement()
              .isInstanceOfSatisfying(
                  GelesenerGeschaeftsvorfall.Vorgang.class,
                  vorgang -> assertThat(vorgang.pruefidentifikator()).contains("55002"));
          assertThat(interchange(gelesen.interchange()))
              .containsEntry("status", "GELESEN")
              .containsEntry("richtung", "EINGANG")
              .containsEntry("absender", netzbetreiber.id())
              .containsEntry("empfaenger", LIEFERANT_ID)
              .containsEntry("referenz", gelesen.unb().kopf().referenz());
          assertThat(
                  jdbc.sql(
                          """
                          select g.pruefidentifikator from edifact.geschaeftsvorfall g
                          where g.nachricht_id = :nachricht
                          """)
                      .param("nachricht", nachricht.nachricht())
                      .query(String.class)
                      .list())
              .containsExactly("55002");
          var rohling = nachrichten.rohling("demo", nachricht.nachricht());
          assertThat(rohling.kopf()).isEqualTo(utilmd.kopf());
          assertThat(rohling.unb()).isEqualTo(gelesen.unb().segment());
          assertThat(rohling.segmente().stream().map(GelesenesSegment::segment))
              .containsExactlyElementsOf(utilmd.segmente());
        });
  }

  @Test
  void gleicheReferenzMitAnderemInhaltIstEineDublette(Scenario scenario) {
    long saat = SAATEN.incrementAndGet();
    var erste =
        new Testinterchange(new Testkennungen(saat), JETZT)
            .bytes(netzbetreiber, LIEFERANT, eingang.gueltig(55005, netzbetreiber, LIEFERANT));
    var zweite =
        new Testinterchange(new Testkennungen(saat), JETZT)
            .bytes(netzbetreiber, LIEFERANT, eingang.gueltig(55006, netzbetreiber, LIEFERANT));
    var ersterEingang = angenommen(erste);
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> "GELESEN".equals(statusDesEingangs(ersterEingang)));

    scenario
        .stimulate(() -> angenommen(zweite))
        .andWaitForEventOfType(InterchangeGelesen.class)
        .matching(InterchangeGelesen::dublette)
        .toArriveAndVerify((gelesen, eingangId) -> {
          assertThat(gelesen.eingang()).isEqualTo(eingangId);
          assertThat(interchange(gelesen.interchange())).containsEntry("status", "DUBLETTE");
          assertThat(
                  nachrichten.rohling("demo", gelesen.nachrichten().getFirst().nachricht()).kopf())
              .isNotNull();
        });
  }

  @Test
  void fremderEmpfaengerIstUnlesbar(Scenario scenario) {
    var fremd = kennungen.codenummer();
    var datei =
        new Testinterchange(kennungen, JETZT)
            .bytes(netzbetreiber, fremd, eingang.gueltig(55037, netzbetreiber, fremd));

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeUnlesbar.class)
        .matching(unlesbar ->
            unlesbar.unb() instanceof Unb.Gelesen gelesen
                && gelesen.kopf().empfaenger().equals(fremd))
        .toArriveAndVerify((unlesbar, eingangId) -> {
          assertThat(unlesbar.eingang()).isEqualTo(eingangId);
          assertThat(unlesbar.befunde())
              .singleElement()
              .satisfies(befund -> assertThat(befund.grund()).isEqualTo(Grund.EMPFAENGER_FALSCH));
          assertThat(unlesbar.nachrichtentyp()).contains("UTILMD");
          assertThat(interchange(unlesbar.interchange()))
              .containsEntry("status", "UNLESBAR")
              .containsEntry("absender", null)
              .containsEntry("referenz", null);
        });
  }

  @Test
  void contrlAnEineFremdeIdNenntIhrenTyp(Scenario scenario) {
    var fremd = kennungen.codenummer();
    var contrl = new Testnachrichten(JETZT).bestaetigung("REF9", netzbetreiber, fremd);
    var datei = new Testinterchange(kennungen, JETZT).bytes(netzbetreiber, fremd, contrl);

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeUnlesbar.class)
        .matching(unlesbar ->
            unlesbar.unb() instanceof Unb.Gelesen gelesen
                && gelesen.kopf().empfaenger().equals(fremd))
        .toArriveAndVerify(unlesbar -> {
          assertThat(unlesbar.befunde())
              .singleElement()
              .satisfies(befund -> assertThat(befund.grund()).isEqualTo(Grund.EMPFAENGER_FALSCH));
          assertThat(unlesbar.nachrichtentyp()).contains("CONTRL");
        });
  }

  @Test
  void einlesenSchliesstSeinePublicationAuchOhneTransaktionAb(Scenario scenario) {
    var datei =
        new Testinterchange(kennungen, JETZT)
            .bytes(netzbetreiber, LIEFERANT, eingang.gueltig(55005, netzbetreiber, LIEFERANT));

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeGelesen.class)
        .matching(gelesen -> gelesen.unb().kopf().absender().equals(netzbetreiber))
        .toArriveAndVerify((gelesen, eingangId) ->
            await()
                .atMost(Duration.ofSeconds(10))
                .until(() -> offenePublikationen(eingangId) == 0));
  }

  private int offenePublikationen(UUID eingang) {
    return jdbc.sql(
            """
            select count(*) from ereignisse.event_publication
            where listener_id like '%InterchangeEinlesen%' and serialized_event like :eingang
            """)
        .param("eingang", "%" + eingang + "%")
        .query(Integer.class)
        .single();
  }

  @Test
  void syntaxfehlerIstUnlesbar(Scenario scenario) {
    var datei =
        new String(
                new Testinterchange(kennungen, JETZT)
                    .bytes(
                        netzbetreiber, LIEFERANT, eingang.gueltig(55036, netzbetreiber, LIEFERANT)),
                ISO_8859_1)
            .replaceFirst("UNT\\+[0-9]+", "UNT+1")
            .getBytes(ISO_8859_1);

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeUnlesbar.class)
        .matching(unlesbar ->
            unlesbar.unb() instanceof Unb.Gelesen gelesen
                && gelesen.kopf().absender().equals(netzbetreiber))
        .toArriveAndVerify(unlesbar ->
            assertThat(unlesbar.befunde())
                .singleElement()
                .satisfies(befund -> {
                  assertThat(befund.grund()).isEqualTo(Grund.ZAEHLER_FALSCH);
                  assertThat(befund.nachricht()).isPresent();
                }));
  }

  @Test
  void auftragWirdAlsDateiMitEigenerReferenzVersandt(Scenario scenario) {
    var contrl = new Testnachrichten(JETZT).bestaetigung("REF7", netzbetreiber, LIEFERANT);
    var auftrag =
        ContrlZumVersand.aus(
            UUID.randomUUID(),
            "demo",
            new Umschlag(LIEFERANT, Contrl.Partnerangabe.aus(netzbetreiber)),
            new Contrl(
                new Nachrichtenkopf("C1", Nachrichtenkennung.CONTRL), contrl.antwort(), List.of()),
            JETZT);

    scenario
        .publish(auftrag)
        .andWaitForEventOfType(DateiZumVersand.class)
        .matching(datei -> datei.auftrag().equals(auftrag.auftrag()))
        .toArriveAndVerify(datei -> {
          var ausgang =
              jdbc.sql(
                      """
                      select referenz, empfaenger, status from edifact.interchange
                      where auftrag_id = :auftrag
                      """)
                  .param("auftrag", auftrag.auftrag())
                  .query()
                  .singleRow();
          assertThat(ausgang)
              .containsEntry("status", "VERSANDT")
              .containsEntry("empfaenger", netzbetreiber.id());
          assertThat(datei.dateiname())
              .isEqualTo(
                  "CONTRL__%s_%s_20261123_%s.txt"
                      .formatted(LIEFERANT_ID, netzbetreiber.id(), ausgang.get("referenz")));
          try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
            assertThat(leser.kopf().referenz()).isEqualTo(ausgang.get("referenz"));
            assertThat(new Nachrichtenleser().lesen(new Nachrichtensammler(leser).next()))
                .isEqualTo(auftrag.contrl());
          }
        });
  }

  @Test
  void eingehendeContrlWirdIhremAuftragZugeordnet(Scenario scenario) {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("REF8", netzbetreiber, LIEFERANT);
    var auftrag =
        ContrlZumVersand.aus(
            UUID.randomUUID(),
            "demo",
            new Umschlag(LIEFERANT, Contrl.Partnerangabe.aus(netzbetreiber)),
            bestaetigung,
            JETZT);
    scenario
        .publish(auftrag)
        .andWaitForEventOfType(DateiZumVersand.class)
        .matching(datei -> datei.auftrag().equals(auftrag.auftrag()))
        .toArrive();
    var unsere =
        jdbc.sql("select referenz from edifact.interchange where auftrag_id = :auftrag")
            .param("auftrag", auftrag.auftrag())
            .query(String.class)
            .single();
    var antwort = new Testnachrichten(JETZT).bestaetigung(unsere, LIEFERANT, netzbetreiber);
    var datei = new Testinterchange(kennungen, JETZT).bytes(netzbetreiber, LIEFERANT, antwort);

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(ContrlEmpfangen.class)
        .matching(empfangen -> empfangen.auftrag().equals(auftrag.auftrag()))
        .toArriveAndVerify(empfangen -> {
          assertThat(empfangen.datenaustauschreferenz()).isEqualTo(unsere);
          assertThat(empfangen.aktion()).isEqualTo(Contrl.Aktion.BESTAETIGT);
          assertThat(empfangen.mandant()).isEqualTo("demo");
        });
  }

  @Test
  void contrlEinesAnderenPartnersWirdNichtZugeordnet(
      Scenario scenario, AssertablePublishedEvents ereignisse) {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("REF10", netzbetreiber, LIEFERANT);
    var auftrag =
        ContrlZumVersand.aus(
            UUID.randomUUID(),
            "demo",
            new Umschlag(LIEFERANT, Contrl.Partnerangabe.aus(netzbetreiber)),
            bestaetigung,
            JETZT);
    scenario
        .publish(auftrag)
        .andWaitForEventOfType(DateiZumVersand.class)
        .matching(datei -> datei.auftrag().equals(auftrag.auftrag()))
        .toArrive();
    var unsere =
        jdbc.sql("select referenz from edifact.interchange where auftrag_id = :auftrag")
            .param("auftrag", auftrag.auftrag())
            .query(String.class)
            .single();
    var anderer = kennungen.codenummer();
    var fremdeAntwort = new Testnachrichten(JETZT).bestaetigung(unsere, LIEFERANT, anderer);
    var datei = new Testinterchange(kennungen, JETZT).bytes(anderer, LIEFERANT, fremdeAntwort);

    scenario
        .stimulate(() -> angenommen(datei))
        .andWaitForEventOfType(InterchangeGelesen.class)
        .matching(gelesen -> gelesen.unb().kopf().absender().equals(anderer))
        .toArrive();
    assertThat(
            ereignisse
                .ofType(ContrlEmpfangen.class)
                .matching(empfangen -> empfangen.auftrag().equals(auftrag.auftrag())))
        .isEmpty();
  }

  @Test
  void datenaustauschreferenzWirdNieWiederverwendet() {
    var erste = Long.parseLong(interchanges.naechsteDatenaustauschreferenz());
    var zweite = Long.parseLong(interchanges.naechsteDatenaustauschreferenz());

    assertThat(zweite).isGreaterThan(erste);
  }

  @Test
  void ausgangJeAuftragNurEinmal() {
    var auftrag = UUID.randomUUID();
    var referenz = interchanges.naechsteDatenaustauschreferenz();

    assertThat(
            interchanges.ausgangAnlegen(
                UUID.randomUUID(), "demo", auftrag, LIEFERANT_ID, "x", referenz, JETZT))
        .isTrue();
    assertThat(
            interchanges.ausgangAnlegen(
                UUID.randomUUID(),
                "demo",
                auftrag,
                LIEFERANT_ID,
                "x",
                interchanges.naechsteDatenaustauschreferenz(),
                JETZT))
        .isFalse();
  }

  private UUID angenommen(byte[] datei) {
    return ((Annahme.Angenommen) annehmen.annehmen("demo", datei, "test")).eingang();
  }

  private String statusDesEingangs(UUID eingang) {
    return jdbc.sql("select status from edifact.interchange where eingang_id = :eingang")
        .param("eingang", eingang)
        .query(String.class)
        .optional()
        .orElse("");
  }

  private Map<String, Object> interchange(UUID id) {
    return jdbc.sql(
            "select status, richtung, absender, empfaenger, referenz from edifact.interchange where id = :id")
        .param("id", id)
        .query()
        .singleRow();
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock testuhr() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }
}
