package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static de.dmnsoftware.mako.prozesse.internal.adapter.web.Vertriebsumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.internal.adapter.web.Vertriebsumgebung.anmeldung;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.Testtokens;
import de.dmnsoftware.mako.prozesse.internal.adapter.web.Vertriebsumgebung.StellbareUhr;
import de.dmnsoftware.mako.prozesse.internal.application.ApiAnfragen;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@MakoIT
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=9900000000011",
      "mako.mandanten[0].marktpartner-ids[0]=9900000000011"
    })
class LieferanmeldungApiIT {

  private static final Instant MONTAG = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);
  private static final StellbareUhr UHR = new StellbareUhr(MONTAG);

  private static volatile CountDownLatch treffpunkt;

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock stellbareUhr() {
      return UHR;
    }

    @Bean
    @Primary
    ApiAnfragen gleichzeitigeAnfragen(@Qualifier("jpaApiAnfragen") ApiAnfragen echte) {
      return new ApiAnfragen() {
        @Override
        public Optional<ApiAnfrage> zumSchluessel(String schluessel) {
          var frueher = echte.zumSchluessel(schluessel);
          var beide = treffpunkt;
          if (beide != null) {
            beide.countDown();
            try {
              beide.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          return frueher;
        }

        @Override
        public void merken(String schluessel, String fingerabdruck, UUID vorgang, Instant jetzt) {
          echte.merken(schluessel, fingerabdruck, vorgang, jetzt);
        }

        @Override
        public int aufraeumen(Instant vor) {
          return echte.aufraeumen(vor);
        }
      };
    }
  }

  private final MockMvcTester mvc;
  private final JdbcClient jdbc;
  private final String issuer;

  @Autowired
  LieferanmeldungApiIT(
      MockMvcTester mvc, JdbcClient jdbc, OAuth2ResourceServerProperties eigenschaften) {
    this.mvc = mvc;
    this.jdbc = jdbc;
    this.issuer = eigenschaften.getJwt().getIssuerUri();
  }

  @BeforeEach
  void uhrZuruecksetzen() {
    UHR.stellen(MONTAG);
    treffpunkt = null;
  }

  @Test
  void anmeldungWirdAngenommenUndIstAbfragbar() {
    var malo = neueMalo();

    var antwort = anmelden(UUID.randomUUID(), anmeldung(malo.id(), BEGINN, "K1"));

    assertThat(antwort).hasStatus(HttpStatus.ACCEPTED);
    assertThat(antwort).bodyJson().extractingPath("$.stand").isEqualTo("ANGELEGT");
    assertThat(antwort).bodyJson().extractingPath("$.malo").isEqualTo(malo.id());
    var ort = antwort.getResponse().getHeader(HttpHeaders.LOCATION);
    assertThat(ort).matches(".*/api/vertrieb/lieferanmeldungen/[0-9a-f-]{36}");
    var stand = abfragen(ort, "vertrieb", MANDANT);
    assertThat(stand).hasStatus(HttpStatus.OK);
    assertThat(stand).bodyJson().extractingPath("$.zuordnungsbeginn").isEqualTo("2026-12-01");
  }

  @Test
  void wiederholungMitGleichemSchluesselLiefertDieselbeAnmeldung() {
    var schluessel = UUID.randomUUID();
    var malo = neueMalo();
    var inhalt = anmeldung(malo.id(), BEGINN, "K2");

    var erste = anmelden(schluessel, inhalt);
    var zweite = anmelden(schluessel, inhalt);

    assertThat(zweite).hasStatus(HttpStatus.ACCEPTED);
    assertThat(zweite.getResponse().getHeader(HttpHeaders.LOCATION))
        .isEqualTo(erste.getResponse().getHeader(HttpHeaders.LOCATION));
    assertThat(
            jdbc.sql(
                    "select count(*) from prozesse.vorgang v join prozesse.marktlokation m"
                        + " on m.id = v.marktlokation_id where m.malo_id = :malo")
                .param("malo", malo.id())
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void gleichzeitigeWiederholungMitGleichemSchluesselLiefertDieselbeAnmeldung() throws Exception {
    var schluessel = UUID.randomUUID();
    var malo = neueMalo();
    var inhalt = anmeldung(malo.id(), BEGINN, "K16");

    var antworten =
        gleichzeitig(() -> anmelden(schluessel, inhalt), () -> anmelden(schluessel, inhalt));

    assertThat(antworten).allSatisfy(antwort -> assertThat(antwort).hasStatus(HttpStatus.ACCEPTED));
    assertThat(antworten)
        .extracting(antwort -> antwort.getResponse().getHeader(HttpHeaders.LOCATION))
        .containsOnly(antworten.getFirst().getResponse().getHeader(HttpHeaders.LOCATION));
    assertThat(vorgaengeFuer(malo.id())).isEqualTo(1);
  }

  @Test
  void gleichzeitigGleicherSchluesselMitAnderemInhaltIst422() throws Exception {
    var schluessel = UUID.randomUUID();
    var malo = neueMalo();

    var antworten =
        gleichzeitig(
            () -> anmelden(schluessel, anmeldung(malo.id(), BEGINN, "K17")),
            () -> anmelden(schluessel, anmeldung(malo.id(), BEGINN, "K18")));

    assertThat(antworten)
        .extracting(antwort -> antwort.getResponse().getStatus())
        .containsExactlyInAnyOrder(
            HttpStatus.ACCEPTED.value(), HttpStatus.UNPROCESSABLE_CONTENT.value());
    assertThat(antworten)
        .filteredOn(antwort -> antwort.getResponse().getStatus() != HttpStatus.ACCEPTED.value())
        .singleElement()
        .satisfies(antwort ->
            assertProblem(antwort, HttpStatus.UNPROCESSABLE_CONTENT, "/probleme/idempotency-key"));
    assertThat(vorgaengeFuer(malo.id())).isEqualTo(1);
  }

  @Test
  void gleichzeitigVerschiedeneSchluesselFuerDieselbeMaloIst409() throws Exception {
    var malo = neueMalo();
    var inhalt = anmeldung(malo.id(), BEGINN, "K19");

    var antworten =
        gleichzeitig(
            () -> anmelden(UUID.randomUUID(), inhalt), () -> anmelden(UUID.randomUUID(), inhalt));

    assertThat(antworten)
        .extracting(antwort -> antwort.getResponse().getStatus())
        .containsExactlyInAnyOrder(HttpStatus.ACCEPTED.value(), HttpStatus.CONFLICT.value());
    assertThat(antworten)
        .filteredOn(antwort -> antwort.getResponse().getStatus() == HttpStatus.CONFLICT.value())
        .singleElement()
        .satisfies(
            antwort -> assertProblem(antwort, HttpStatus.CONFLICT, "/probleme/offene-anmeldung"));
    assertThat(vorgaengeFuer(malo.id())).isEqualTo(1);
  }

  @Test
  void gleichzeitigVerschiedeneSchluesselFuerBelieferteMaloIst409() throws Exception {
    var malo = neueMalo();
    anmelden(UUID.randomUUID(), anmeldung(malo.id(), LocalDate.of(2026, 12, 2), "K20"));
    var inhalt = anmeldung(malo.id(), BEGINN, "K21");

    var antworten =
        gleichzeitig(
            () -> anmelden(UUID.randomUUID(), inhalt), () -> anmelden(UUID.randomUUID(), inhalt));

    assertThat(antworten)
        .extracting(antwort -> antwort.getResponse().getStatus())
        .containsExactlyInAnyOrder(HttpStatus.ACCEPTED.value(), HttpStatus.CONFLICT.value());
    assertThat(vorgaengeFuer(malo.id())).isEqualTo(2);
  }

  @Test
  void gleicherSchluesselMitAnderemInhaltIst422() {
    var schluessel = UUID.randomUUID();
    var malo = neueMalo();
    anmelden(schluessel, anmeldung(malo.id(), BEGINN, "K3"));

    assertProblem(
        anmelden(schluessel, anmeldung(malo.id(), BEGINN, "K4")),
        HttpStatus.UNPROCESSABLE_CONTENT,
        "/probleme/idempotency-key");
  }

  @Test
  void ohneSchluesselIst400() {
    var antwort =
        mvc.post()
            .uri("/api/vertrieb/lieferanmeldungen")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("vertrieb", MANDANT))
            .contentType(MediaType.APPLICATION_JSON)
            .content(anmeldung(neueMalo().id(), BEGINN, "K5"))
            .exchange();

    assertProblem(antwort, HttpStatus.BAD_REQUEST, "/probleme/eingabe");
  }

  @Test
  void formfehlerIst400OhneEingabewerte() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K6")
                .replace("\"land\": \"DE\"", "\"land\": \"Xyzzy\""));

    assertProblem(antwort, HttpStatus.BAD_REQUEST, "/probleme/eingabe");
    assertThat(antwort).bodyText().doesNotContain("Xyzzy");
  }

  @Test
  void zeichenAusserhalbVonUnocIst400MitFeldUndZeichen() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K22")
                .replace("\"nachname\": \"Beispiel\"", "\"nachname\": \"Şahinoglu\""));

    assertProblem(antwort, HttpStatus.BAD_REQUEST, "/probleme/zeichensatz");
    assertThat(antwort).bodyJson().extractingPath("$.feld").isEqualTo("kunde.nachname");
    assertThat(antwort).bodyJson().extractingPath("$.zeichen").isEqualTo("U+015E");
    assertThat(antwort).bodyText().doesNotContain("ahinoglu");
  }

  @Test
  void zeilenumbruchIst400() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K23")
                .replace("\"ort\": \"Musterstadt\"", "\"ort\": \"Muster\\nstadt\""));

    assertProblem(antwort, HttpStatus.BAD_REQUEST, "/probleme/zeichensatz");
    assertThat(antwort).bodyJson().extractingPath("$.feld").isEqualTo("korrespondenzanschrift.ort");
    assertThat(antwort).bodyJson().extractingPath("$.zeichen").isEqualTo("U+000A");
  }

  @Test
  void umlauteAusLatin1WerdenAngenommen() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K24")
                .replace("\"nachname\": \"Beispiel\"", "\"nachname\": \"Müller-Lüdenscheidt\""));

    assertThat(antwort).hasStatus(HttpStatus.ACCEPTED);
  }

  @Test
  void firmaWirdAngenommen() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K12")
                .replace(
                    "{\"nachname\": \"Beispiel\", \"vorname\": \"Erika\"}",
                    "{\"firmenname\": \"Muster Metallbau GmbH\"}")
                .replace("\"HAUSHALT\"", "\"KEIN_HAUSHALT\""));

    assertThat(antwort).hasStatus(HttpStatus.ACCEPTED);
  }

  @Test
  void personUndFirmaZugleichIst400() {
    var antwort =
        anmelden(
            UUID.randomUUID(),
            anmeldung(neueMalo().id(), BEGINN, "K13")
                .replace(
                    "\"vorname\": \"Erika\"}",
                    "\"vorname\": \"Erika\", \"firmenname\": \"Muster GmbH\"}"));

    assertProblem(antwort, HttpStatus.BAD_REQUEST, "/probleme/eingabe");
  }

  @Test
  void ohneTokenAntwortetDerEntryPointOhneProblemBody() {
    var antwort =
        mvc.post()
            .uri("/api/vertrieb/lieferanmeldungen")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(anmeldung(neueMalo().id(), BEGINN, "K14"))
            .exchange();

    assertThat(antwort)
        .hasStatus(HttpStatus.UNAUTHORIZED)
        .headers()
        .hasValue(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    assertThat(antwort).bodyText().isEmpty();
  }

  @Test
  void falscheRolleBekommt403VonSpringSecurity() {
    var antwort =
        mvc.post()
            .uri("/api/vertrieb/lieferanmeldungen")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("sachbearbeitung", MANDANT))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(anmeldung(neueMalo().id(), BEGINN, "K15"))
            .exchange();

    assertThat(antwort).hasStatus(HttpStatus.FORBIDDEN);
    assertThat(antwort).bodyText().doesNotContain("/probleme/");
  }

  @Test
  void falschePruefzifferIst422OhneEingabewerte() {
    var richtig = neueMalo().id();
    var falsch = richtig.substring(0, 10) + (char) ('0' + (richtig.charAt(10) - '0' + 1) % 10);

    var antwort = anmelden(UUID.randomUUID(), anmeldung(falsch, BEGINN, "K7"));

    assertProblem(antwort, HttpStatus.UNPROCESSABLE_CONTENT, "/probleme/pruefziffer");
    assertThat(antwort).bodyJson().extractingPath("$.feld").isEqualTo("malo");
    assertThat(antwort).bodyText().doesNotContain(falsch);
  }

  @Test
  void zuFruehIst422MitFruehestemBeginn() {
    var antwort =
        anmelden(UUID.randomUUID(), anmeldung(neueMalo().id(), LocalDate.of(2026, 11, 24), "K8"));

    assertProblem(antwort, HttpStatus.UNPROCESSABLE_CONTENT, "/probleme/vorlauffrist");
    assertThat(antwort).bodyJson().extractingPath("$.fruehesterBeginn").isEqualTo("2026-11-25");
  }

  @Test
  void offeneAnmeldungFuerMaloUndBeginnIst409() {
    var malo = neueMalo();
    anmelden(UUID.randomUUID(), anmeldung(malo.id(), BEGINN, "K9"));

    assertProblem(
        anmelden(UUID.randomUUID(), anmeldung(malo.id(), BEGINN, "K9")),
        HttpStatus.CONFLICT,
        "/probleme/offene-anmeldung");
  }

  @Test
  void ohneWerktagskalenderIst503() {
    UHR.stellen(Instant.parse("2040-03-01T09:00:00Z"));

    assertProblem(
        anmelden(UUID.randomUUID(), anmeldung(neueMalo().id(), LocalDate.of(2040, 4, 1), "K10")),
        HttpStatus.SERVICE_UNAVAILABLE,
        "/probleme/kalenderluecke");
  }

  @Test
  void fremderMandantSiehtDieAnmeldungNicht() {
    var ort =
        anmelden(UUID.randomUUID(), anmeldung(neueMalo().id(), BEGINN, "K11"))
            .getResponse()
            .getHeader(HttpHeaders.LOCATION);

    assertProblem(
        abfragen(ort, "vertrieb", "9900000000037"),
        HttpStatus.NOT_FOUND,
        "/probleme/nicht-gefunden");
  }

  @Test
  void unbekannteIdIst404() {
    assertProblem(
        abfragen(
            "/api/vertrieb/lieferanmeldungen/" + UUID.randomUUID(), "sachbearbeitung", MANDANT),
        HttpStatus.NOT_FOUND,
        "/probleme/nicht-gefunden");
  }

  private List<MvcTestResult> gleichzeitig(
      Supplier<MvcTestResult> erste, Supplier<MvcTestResult> zweite) throws Exception {
    treffpunkt = new CountDownLatch(2);
    var parallel = CompletableFuture.supplyAsync(zweite, Thread::startVirtualThread);
    var eigene = erste.get();
    return List.of(eigene, parallel.get(20, TimeUnit.SECONDS));
  }

  private long vorgaengeFuer(String malo) {
    return jdbc.sql(
            "select count(*) from prozesse.vorgang v join prozesse.marktlokation m"
                + " on m.id = v.marktlokation_id where m.malo_id = :malo")
        .param("malo", malo)
        .query(Long.class)
        .single();
  }

  private MvcTestResult anmelden(UUID schluessel, String inhalt) {
    return mvc.post()
        .uri("/api/vertrieb/lieferanmeldungen")
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("vertrieb", MANDANT))
        .header("Idempotency-Key", schluessel.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(inhalt)
        .exchange();
  }

  private MvcTestResult abfragen(String ort, String rolle, String mandant) {
    return mvc.get()
        .uri(ort)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rolle, mandant))
        .exchange();
  }

  private String token(String rolle, String mandant) {
    return Testtokens.fuer(issuer, mandant, rolle);
  }

  private static void assertProblem(MvcTestResult antwort, HttpStatus status, String typ) {
    assertThat(antwort).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(antwort).bodyJson().extractingPath("$.type").isEqualTo(typ);
  }
}
