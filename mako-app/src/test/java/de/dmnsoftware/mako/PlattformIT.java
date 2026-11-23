package de.dmnsoftware.mako;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.endpoint.web.PathMappedEndpoints;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@MakoIT
class PlattformIT {

  private final MockMvcTester mvc;
  private final JdbcClient jdbc;
  private final PathMappedEndpoints endpoints;
  private final CompletedEventPublications abgeschlosseneEreignisse;
  private final String issuer;

  @Autowired
  PlattformIT(
      MockMvcTester mvc,
      JdbcClient jdbc,
      PathMappedEndpoints endpoints,
      CompletedEventPublications abgeschlosseneEreignisse,
      OAuth2ResourceServerProperties resourceServerProperties) {
    this.mvc = mvc;
    this.jdbc = jdbc;
    this.endpoints = endpoints;
    this.abgeschlosseneEreignisse = abgeschlosseneEreignisse;
    this.issuer = resourceServerProperties.getJwt().getIssuerUri();
  }

  @Test
  void schemasUndHistorienSindAngelegt() {
    var schemasMitHistorie =
        jdbc.sql(
                """
                select table_schema from information_schema.tables
                where table_name = 'flyway_schema_history'
                """)
            .query(String.class)
            .list();

    assertThat(schemasMitHistorie)
        .containsExactlyInAnyOrder(
            "transport", "edifact", "pruefung", "prozesse", "messwerte", "klaerfall", "ereignisse");
  }

  @Test
  void appVerbindetSichOhneSuperuserRechte() {
    var rolle =
        jdbc.sql("select current_user, rolsuper from pg_roles where rolname = current_user")
            .query((zeile, nummer) -> Map.entry(zeile.getString(1), zeile.getBoolean(2)))
            .single();

    assertThat(rolle).isEqualTo(Map.entry("mako_app", false));
  }

  @Test
  void eventRegistryLiestAusSchemaEreignisse() {
    assertThat(abgeschlosseneEreignisse.findAll()).isEmpty();
  }

  @Test
  void healthIstUp() {
    assertThat(mvc.get().uri("/actuator/health"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("UP");
  }

  @Test
  void infoIstOhneTokenErreichbar() {
    assertThat(mvc.get().uri("/actuator/info")).hasStatusOk();
  }

  @Test
  void nurHealthUndInfoSindGemappt() {
    assertThat(endpoints.getAllPaths())
        .containsExactlyInAnyOrder("/actuator/health", "/actuator/info");
  }

  @Test
  void ohneTokenGibt401OhneDetails() {
    assertAbgewiesen(mvc.get().uri("/api/klaerfaelle").exchange());
  }

  @Test
  void postOhneTokenLegtKeineSessionAn() {
    var aufruf = mvc.post().uri("/api/klaerfaelle").exchange();

    assertAbgewiesen(aufruf);
    assertThat(aufruf).doesNotContainHeader(HttpHeaders.SET_COOKIE);
    assertThat(aufruf.getMvcResult().getRequest().getSession(false)).isNull();
  }

  @Test
  void gueltigesTokenTrifftAufDenyAll() throws JOSEException {
    var token = signiert(TestUmgebung.testschluessel(), gueltigeClaims().build());

    assertThat(mitToken(token)).hasStatus(HttpStatus.FORBIDDEN);
  }

  static Stream<Named<UnaryOperator<JWTClaimsSet.Builder>>> manipulierteClaims() {
    var vorEinerStunde = Instant.now().minusSeconds(3600);
    return Stream.of(
        fall("falsche Audience", claims -> claims.audience("fremder-client")),
        fall("ohne Audience", claims -> claims.audience((String) null)),
        fall("falscher Issuer", claims -> claims.issuer("http://localhost:8080/realms/fremd")),
        fall(
            "abgelaufen",
            claims ->
                claims
                    .issueTime(Date.from(vorEinerStunde))
                    .expirationTime(Date.from(vorEinerStunde.plusSeconds(300)))),
        fall("ohne exp", claims -> claims.expirationTime(null)),
        fall(
            "nbf in der Zukunft",
            claims -> claims.notBeforeTime(Date.from(Instant.now().plusSeconds(3600)))));
  }

  @ParameterizedTest
  @MethodSource("manipulierteClaims")
  void manipulierteClaimsGeben401(UnaryOperator<JWTClaimsSet.Builder> manipulation)
      throws JOSEException {
    var claims = manipulation.apply(gueltigeClaims()).build();

    assertAbgewiesen(mitToken(signiert(TestUmgebung.testschluessel(), claims)));
  }

  @Test
  void fremderSchluesselGibt401() throws JOSEException {
    var fremderSchluessel =
        new RSAKeyGenerator(2048).keyID(TestUmgebung.testschluessel().getKeyID()).generate();

    assertAbgewiesen(mitToken(signiert(fremderSchluessel, gueltigeClaims().build())));
  }

  @Test
  void unsigniertesTokenGibt401() {
    var token = new PlainJWT(gueltigeClaims().build()).serialize();

    assertAbgewiesen(mitToken(token));
  }

  @Test
  void hmacMitOeffentlichemSchluesselGibt401() throws JOSEException {
    var schluessel = TestUmgebung.testschluessel();
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.HS256).keyID(schluessel.getKeyID()).build(),
            gueltigeClaims().build());
    jwt.sign(new MACSigner(schluessel.toRSAPublicKey().getEncoded()));

    assertAbgewiesen(mitToken(jwt.serialize()));
  }

  @Test
  void protectedResourceMetadataIstKorrekt() {
    var metadata = assertThat(mvc.get().uri("/.well-known/oauth-protected-resource"));

    metadata.hasStatusOk();
    metadata
        .bodyJson()
        .extractingPath("$.tls_client_certificate_bound_access_tokens")
        .isEqualTo(false);
    metadata.bodyJson().extractingPath("$.authorization_servers").isEqualTo(List.of(issuer));
    metadata.bodyJson().extractingPath("$.bearer_methods_supported").isEqualTo(List.of("header"));
  }

  private static Named<UnaryOperator<JWTClaimsSet.Builder>> fall(
      String name, UnaryOperator<JWTClaimsSet.Builder> manipulation) {
    return Named.of(name, manipulation);
  }

  private JWTClaimsSet.Builder gueltigeClaims() {
    var jetzt = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(issuer)
        .audience("mako-app")
        .subject("sachbearbeitung")
        .issueTime(Date.from(jetzt))
        .expirationTime(Date.from(jetzt.plusSeconds(300)))
        .claim("realm_access", Map.of("roles", List.of("sachbearbeitung")));
  }

  private static String signiert(RSAKey schluessel, JWTClaimsSet claims) throws JOSEException {
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(schluessel.getKeyID()).build(), claims);
    jwt.sign(new RSASSASigner(schluessel));
    return jwt.serialize();
  }

  private MvcTestResult mitToken(String token) {
    return mvc.get()
        .uri("/api/klaerfaelle")
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
        .exchange();
  }

  private static void assertAbgewiesen(MvcTestResult aufruf) {
    assertThat(aufruf)
        .hasStatus(HttpStatus.UNAUTHORIZED)
        .headers()
        .hasValue(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
  }
}
