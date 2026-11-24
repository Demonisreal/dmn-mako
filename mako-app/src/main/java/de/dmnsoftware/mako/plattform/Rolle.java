package de.dmnsoftware.mako.plattform;

import java.util.Arrays;
import java.util.Optional;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

enum Rolle {
  SACHBEARBEITUNG("sachbearbeitung"),
  TEAMLEITUNG("teamleitung"),
  ADMIN("admin"),
  VERTRIEB("vertrieb");

  private final String keycloakName;

  Rolle(String keycloakName) {
    this.keycloakName = keycloakName;
  }

  static Optional<Rolle> ausKeycloak(String keycloakName) {
    return Arrays.stream(values())
        .filter(rolle -> rolle.keycloakName.equals(keycloakName))
        .findFirst();
  }

  GrantedAuthority authority() {
    return new SimpleGrantedAuthority("ROLE_" + keycloakName);
  }
}
