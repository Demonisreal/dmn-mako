package de.dmnsoftware.mako.messwerte.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MesswerteImportiert(
    UUID ereignis,
    String mandant,
    UUID nachricht,
    String meldepunkt,
    Messwertart art,
    Instant version,
    boolean korrektur,
    Instant importiertUm,
    List<ImportierteZeitreihe> zeitreihen) {

  public MesswerteImportiert {
    zeitreihen = List.copyOf(zeitreihen);
  }
}
