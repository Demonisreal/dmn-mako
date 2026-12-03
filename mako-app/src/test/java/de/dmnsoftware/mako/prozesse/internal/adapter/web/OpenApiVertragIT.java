package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.Testtokens;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

@MakoIT
class OpenApiVertragIT {

  private static final Path VERTRAG = Path.of("../docs/api/vertrieb.yaml");
  private static final Path ERZEUGT = Path.of("target/vertrieb.yaml");
  private static final List<String> FACHLICHE_FEHLER = List.of("404", "409", "422", "503");

  private final MockMvcTester mvc;
  private final String issuer;

  @Autowired
  OpenApiVertragIT(MockMvcTester mvc, OAuth2ResourceServerProperties eigenschaften) {
    this.mvc = mvc;
    this.issuer = eigenschaften.getJwt().getIssuerUri();
  }

  @Test
  void schnittstelleEntsprichtDemEingechecktenVertrag() throws IOException {
    var erzeugt = schnittstelle();
    Files.writeString(ERZEUGT, erzeugt, StandardCharsets.UTF_8);

    assertThat(erzeugt)
        .as("Vertrag weicht ab, neuer Stand liegt in mako-app/" + ERZEUGT)
        .isEqualTo(Files.readString(VERTRAG, StandardCharsets.UTF_8));
  }

  @Test
  void jedeOperationIstBeschriebenUndNenntIhreFehler() {
    var vertrag = new YAMLMapper().readTree(schnittstelle());
    var operationen =
        StreamSupport.stream(vertrag.get("paths").spliterator(), false)
            .flatMap(pfad -> StreamSupport.stream(pfad.spliterator(), false))
            .toList();

    assertThat(operationen)
        .isNotEmpty()
        .allSatisfy(operation -> {
          assertThat(operation.path("summary").asString()).isNotBlank();
          assertThat(operation.get("responses").propertyNames()).contains("400", "401", "403");
          FACHLICHE_FEHLER.stream()
              .filter(code -> operation.get("responses").has(code))
              .forEach(code -> assertThat(schema(operation, code)).endsWith("/ProblemDetail"));
        });
  }

  @Test
  void anmeldungBeschreibtDenIdempotencyKey() {
    var vertrag = new YAMLMapper().readTree(schnittstelle());
    var parameter = vertrag.at("/paths/~1api~1vertrieb~1lieferanmeldungen/post/parameters");

    assertThat(StreamSupport.stream(parameter.spliterator(), false))
        .anySatisfy(kopf -> {
          assertThat(kopf.path("name").asString()).isEqualTo("Idempotency-Key");
          assertThat(kopf.path("in").asString()).isEqualTo("header");
          assertThat(kopf.path("required").asBoolean()).isTrue();
          assertThat(kopf.path("description").asString()).isNotBlank();
        });
  }

  @Test
  void ohneAnmeldungGibtEsKeineSchnittstellenbeschreibung() {
    assertThat(mvc.get().uri("/v3/api-docs.yaml").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  private String schnittstelle() {
    var antwort =
        mvc.get()
            .uri("/v3/api-docs.yaml")
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer " + Testtokens.fuer(issuer, "9900000000011", "sachbearbeitung"))
            .exchange();
    assertThat(antwort).hasStatus(HttpStatus.OK);
    return new String(antwort.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
  }

  private static String schema(JsonNode operation, String code) {
    var inhalt = operation.get("responses").get(code).path("content");
    return StreamSupport.stream(inhalt.spliterator(), false)
        .map(art -> art.path("schema").path("$ref").asString())
        .findFirst()
        .orElse("");
  }
}
