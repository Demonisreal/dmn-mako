package de.dmnsoftware.edifact.interchange;

import java.util.Objects;
import java.util.Optional;

public record Nachrichtenkopf(
    String referenz,
    Nachrichtenkennung kennung,
    Optional<String> zuordnungsreferenz,
    Optional<Uebermittlungsstatus> uebermittlung) {

  public Nachrichtenkopf {
    if (referenz.isEmpty() || referenz.length() > 14) {
      throw new IllegalArgumentException("Nachrichtenreferenz ist nicht an..14");
    }
    Objects.requireNonNull(kennung);
    if (zuordnungsreferenz.filter(String::isEmpty).isPresent()) {
      throw new IllegalArgumentException("Leere Zuordnungsreferenz");
    }
  }

  public Nachrichtenkopf(String referenz, Nachrichtenkennung kennung) {
    this(referenz, kennung, Optional.empty(), Optional.empty());
  }
}
