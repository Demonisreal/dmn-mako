package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.internal.application.ApiAnfragen;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaApiAnfragen implements ApiAnfragen {

  private final ApiAnfrageRepository anfragen;

  JpaApiAnfragen(ApiAnfrageRepository anfragen) {
    this.anfragen = anfragen;
  }

  @Override
  public Optional<ApiAnfrage> zumSchluessel(String schluessel) {
    return anfragen
        .findById(schluessel)
        .map(anfrage -> new ApiAnfrage(anfrage.vorgang(), anfrage.fingerabdruck()));
  }

  @Override
  public void merken(String schluessel, String fingerabdruck, UUID vorgang, Instant jetzt) {
    anfragen.save(new ApiAnfrageEntity(schluessel, fingerabdruck, vorgang, jetzt));
  }

  @Override
  public int aufraeumen(Instant vor) {
    return anfragen.aufraeumen(vor);
  }
}
