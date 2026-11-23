package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public record Oder(List<Bedingungsausdruck> teile) implements Bedingungsausdruck {

  public Oder {
    teile = List.copyOf(teile);
    if (teile.size() < 2) {
      throw new IllegalArgumentException("Verknüpfung braucht mindestens zwei Teile");
    }
  }
}
