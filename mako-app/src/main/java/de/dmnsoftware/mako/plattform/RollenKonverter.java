package de.dmnsoftware.mako.plattform;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

final class RollenKonverter implements Converter<Jwt, Collection<GrantedAuthority>> {

  @Override
  public Collection<GrantedAuthority> convert(Jwt jwt) {
    if (!(jwt.getClaims().get("realm_access") instanceof Map<?, ?> realmAccess)
        || !(realmAccess.get("roles") instanceof Collection<?> rollen)) {
      return List.of();
    }
    return rollen.stream()
        .filter(String.class::isInstance)
        .map(String.class::cast)
        .flatMap(name -> Rolle.ausKeycloak(name).stream())
        .map(Rolle::authority)
        .toList();
  }
}
