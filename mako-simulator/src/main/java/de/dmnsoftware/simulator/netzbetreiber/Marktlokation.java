package de.dmnsoftware.simulator.netzbetreiber;

import java.time.LocalDate;
import java.util.Optional;

public record Marktlokation(
    String id, Optional<Zuordnung> zuordnung, boolean inMarktkommunikation) {

  public Optional<Zuordnung> zuordnungAm(LocalDate tag) {
    return zuordnung.filter(z -> !z.seit().isAfter(tag));
  }
}
