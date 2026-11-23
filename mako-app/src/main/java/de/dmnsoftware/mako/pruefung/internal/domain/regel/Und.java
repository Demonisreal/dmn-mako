package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public record Und(List<Bedingungsausdruck> teile) implements Bedingungsausdruck {

  public Und {
    teile = List.copyOf(teile);
    if (teile.size() == 1) {
      throw new IllegalArgumentException("Und mit einem Teil ist kein Ausdruck");
    }
  }

  public boolean immer() {
    return teile.isEmpty();
  }
}
