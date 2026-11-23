package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Wiedervorlage;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class ImportpostenWiedervorlage implements Wiedervorlage {

  private final Importposten importposten;
  private final Clock uhr;

  ImportpostenWiedervorlage(Importposten importposten, Clock uhr) {
    this.importposten = importposten;
    this.uhr = uhr;
  }

  @Override
  @Transactional
  public boolean erneutVerarbeiten(String mandant, UUID nachricht) {
    return importposten.erneutOeffnen(mandant, nachricht, Instant.now(uhr));
  }
}
