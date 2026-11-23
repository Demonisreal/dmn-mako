package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record Energiemenge(
    Instant beginn,
    Instant ende,
    Messwertstatus status,
    BigDecimal wert,
    List<Zusatzangabe> zusatzangaben) {

  public Energiemenge {
    zusatzangaben = List.copyOf(zusatzangaben);
  }
}
