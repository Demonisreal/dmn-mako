package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.internal.application.Eingaenge;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaEingaenge implements Eingaenge {

  private final EingangVerarbeitetRepository eingaenge;

  JpaEingaenge(EingangVerarbeitetRepository eingaenge) {
    this.eingaenge = eingaenge;
  }

  @Override
  public boolean erstmals(UUID nachricht, String vorgangsnummer, Instant jetzt) {
    var schluessel = new EingangVerarbeitetEntity.Schluessel(nachricht, vorgangsnummer);
    if (eingaenge.existsById(schluessel)) {
      return false;
    }
    eingaenge.save(new EingangVerarbeitetEntity(schluessel, jetzt));
    return true;
  }
}
