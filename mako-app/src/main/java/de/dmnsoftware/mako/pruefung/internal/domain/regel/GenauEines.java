package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public record GenauEines(List<Bedingungsausdruck> teile) implements Bedingungsausdruck {

  public GenauEines {
    teile = List.copyOf(teile);
    if (teile.size() < 2) {
      throw new IllegalArgumentException("Verknüpfung braucht mindestens zwei Teile");
    }
  }
}
