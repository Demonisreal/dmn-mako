package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public record Zweig(Bedingungsausdruck waechter, List<Anforderung> anforderungen) {

  public Zweig {
    anforderungen = List.copyOf(anforderungen);
  }

  public boolean ohneWaechter() {
    return waechter.equals(Bedingungsausdruck.IMMER);
  }
}
