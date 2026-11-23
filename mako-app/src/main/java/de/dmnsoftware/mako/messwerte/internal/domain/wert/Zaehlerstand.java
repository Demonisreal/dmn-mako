package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import de.dmnsoftware.edifact.nachricht.Mscons;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public record Zaehlerstand(
    Instant zeitpunkt,
    Messwertstatus status,
    BigDecimal wert,
    Optional<Mscons.Ablesung> ablesung,
    Optional<Instant> aenderungszeitpunkt,
    List<Zusatzangabe> zusatzangaben) {

  public Zaehlerstand {
    zusatzangaben = List.copyOf(zusatzangaben);
  }
}
