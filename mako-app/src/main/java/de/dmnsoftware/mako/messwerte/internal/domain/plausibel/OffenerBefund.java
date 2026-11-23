package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import java.time.Instant;
import java.util.List;

public record OffenerBefund(
    long id,
    Plausibilitaetsregel regel,
    Instant beginn,
    Instant ende,
    int anzahl,
    List<Long> lieferungen) {

  public OffenerBefund {
    lieferungen = List.copyOf(lieferungen);
  }
}
