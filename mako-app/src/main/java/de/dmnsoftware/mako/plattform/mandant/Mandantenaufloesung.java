package de.dmnsoftware.mako.plattform.mandant;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

final class Mandantenaufloesung implements CurrentTenantIdentifierResolver<String> {

  static final String OHNE_MANDANT = "-";

  @Override
  public String resolveCurrentTenantIdentifier() {
    return Mandantenkontext.aktueller().orElse(OHNE_MANDANT);
  }

  @Override
  public boolean validateExistingCurrentSessions() {
    return true;
  }
}
