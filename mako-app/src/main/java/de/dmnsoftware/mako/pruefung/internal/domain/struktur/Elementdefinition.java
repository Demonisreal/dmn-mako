package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.Set;

public record Elementdefinition(
    String de,
    int element,
    int komponente,
    Migstatus status,
    Elementformat format,
    Set<String> wertevorrat) {

  public Elementdefinition {
    if (element < 0 || komponente < 0) {
      throw new IllegalArgumentException("Elementposition ist negativ");
    }
    wertevorrat = Set.copyOf(wertevorrat);
  }
}
