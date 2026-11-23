package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class RollenKonverterTest {

  private final RollenKonverter konverter = new RollenKonverter();

  @Test
  void fachrollenWerdenZuSpringRollen() {
    var jwt =
        jwt(
            Map.of(
                "realm_access",
                Map.of("roles", List.of("sachbearbeitung", "teamleitung", "admin"))));

    assertThat(konverter.convert(jwt))
        .extracting(GrantedAuthority::getAuthority)
        .containsExactly("ROLE_sachbearbeitung", "ROLE_teamleitung", "ROLE_admin");
  }

  @Test
  void keycloakStandardrollenWerdenIgnoriert() {
    var jwt =
        jwt(
            Map.of(
                "realm_access",
                Map.of(
                    "roles",
                    List.of(
                        "default-roles-mako",
                        "offline_access",
                        "uma_authorization",
                        "sachbearbeitung"))));

    assertThat(konverter.convert(jwt))
        .extracting(GrantedAuthority::getAuthority)
        .containsExactly("ROLE_sachbearbeitung");
  }

  @Test
  void unbekannteRollenWerdenIgnoriert() {
    var jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("superuser", "Admin"))));

    assertThat(konverter.convert(jwt)).isEmpty();
  }

  @Test
  void ohneRealmAccessGibtEsKeineRolle() {
    var jwt = jwt(Map.of("sub", "sachbearbeitung"));

    assertThat(konverter.convert(jwt)).isEmpty();
  }

  @Test
  void rollenAusFremdenClaimsZaehlenNicht() {
    var jwt =
        jwt(
            Map.of(
                "roles", List.of("admin"),
                "resource_access", Map.of("mako-app", Map.of("roles", List.of("admin")))));

    assertThat(konverter.convert(jwt)).isEmpty();
  }

  @Test
  void rollenOhneListeZaehlenNicht() {
    var jwt = jwt(Map.of("realm_access", Map.of("roles", "admin")));

    assertThat(konverter.convert(jwt)).isEmpty();
  }

  @Test
  void eintraegeOhneTextWerdenIgnoriert() {
    var jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("teamleitung", 42))));

    assertThat(konverter.convert(jwt))
        .extracting(GrantedAuthority::getAuthority)
        .containsExactly("ROLE_teamleitung");
  }

  private static Jwt jwt(Map<String, Object> claims) {
    return Jwt.withTokenValue("testtoken")
        .header("alg", "RS256")
        .claims(c -> c.putAll(claims))
        .build();
  }
}
