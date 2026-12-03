package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static de.dmnsoftware.mako.prozesse.internal.adapter.web.Vertriebsumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.internal.adapter.web.Vertriebsumgebung.anmeldung;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.Testtokens;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@MakoIT
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=9900000000011",
      "mako.mandanten[0].marktpartner-ids[0]=9900000000011"
    })
class RollenmatrixIT {

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock montag() {
      return Clock.fixed(Instant.parse("2026-11-23T09:00:00Z"), ZoneOffset.UTC);
    }
  }

  private static final List<String> ROLLEN =
      List.of("ohne Token", "sachbearbeitung", "teamleitung", "admin", "vertrieb");

  private static final Map<String, List<HttpStatus>> ERWARTET =
      Map.of(
          "POST /api/vertrieb/lieferanmeldungen",
          List.of(
              HttpStatus.UNAUTHORIZED,
              HttpStatus.FORBIDDEN,
              HttpStatus.FORBIDDEN,
              HttpStatus.FORBIDDEN,
              HttpStatus.ACCEPTED),
          "GET /api/vertrieb/lieferanmeldungen/{id}",
          List.of(
              HttpStatus.UNAUTHORIZED,
              HttpStatus.OK,
              HttpStatus.OK,
              HttpStatus.FORBIDDEN,
              HttpStatus.OK));

  private final MockMvcTester mvc;
  private final RequestMappingHandlerMapping zuordnung;
  private final String issuer;

  @Autowired
  RollenmatrixIT(
      MockMvcTester mvc,
      @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping zuordnung,
      OAuth2ResourceServerProperties eigenschaften) {
    this.mvc = mvc;
    this.zuordnung = zuordnung;
    this.issuer = eigenschaften.getJwt().getIssuerUri();
  }

  @Test
  void jederEndpunktHatEineZeile() {
    var endpunkte =
        zuordnung.getHandlerMethods().keySet().stream()
            .flatMap(info ->
                info.getPatternValues().stream()
                    .filter(muster -> muster.startsWith("/api/"))
                    .flatMap(muster ->
                        info.getMethodsCondition().getMethods().stream()
                            .map(methode -> methode.name() + " " + muster)))
            .toList();

    assertThat(ERWARTET.keySet()).containsExactlyInAnyOrderElementsOf(endpunkte);
  }

  @Test
  void jedeRolleBekommtDenErwartetenStatus() {
    var vorhanden =
        mvc.post()
            .uri("/api/vertrieb/lieferanmeldungen")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("vertrieb"))
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(anmeldung(neueMalo().id(), LocalDate.of(2026, 12, 1), "K1"))
            .exchange()
            .getResponse()
            .getHeader(HttpHeaders.LOCATION);
    Map<String, Supplier<MockMvcRequestBuilder>> aufrufe = new LinkedHashMap<>();
    aufrufe.put(
        "POST /api/vertrieb/lieferanmeldungen",
        () ->
            mvc.post()
                .uri("/api/vertrieb/lieferanmeldungen")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(anmeldung(neueMalo().id(), LocalDate.of(2026, 12, 1), "K2")));
    aufrufe.put("GET /api/vertrieb/lieferanmeldungen/{id}", () -> mvc.get().uri(vorhanden));

    assertThat(aufrufe.keySet()).containsExactlyInAnyOrderElementsOf(ERWARTET.keySet());
    aufrufe.forEach((endpunkt, aufruf) -> {
      for (int i = 0; i < ROLLEN.size(); i++) {
        var rolle = ROLLEN.get(i);
        var anfrage = aufruf.get();
        rollenToken(rolle)
            .ifPresent(token -> anfrage.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
        assertThat(anfrage.exchange())
            .as(endpunkt + " als " + rolle)
            .hasStatus(ERWARTET.get(endpunkt).get(i));
      }
    });
  }

  private Optional<String> rollenToken(String rolle) {
    return rolle.equals("ohne Token") ? Optional.empty() : Optional.of(token(rolle));
  }

  private String token(String rolle) {
    return Testtokens.fuer(issuer, MANDANT, rolle);
  }
}
