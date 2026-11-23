package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record Befund(
    Plausibilitaetsregel regel,
    Instant beginn,
    Instant ende,
    int anzahl,
    Map<String, String> details,
    List<Long> lieferungen) {

  public Befund {
    details = Map.copyOf(details);
    lieferungen = List.copyOf(lieferungen);
  }
}
