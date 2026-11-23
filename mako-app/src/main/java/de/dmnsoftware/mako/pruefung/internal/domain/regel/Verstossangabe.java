package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.Optional;

public record Verstossangabe(Optional<Verstossart> zuWenig, Optional<Verstossart> zuViel) {

  public Verstossangabe {
    if (zuWenig.isEmpty() && zuViel.isEmpty()) {
      throw new IllegalArgumentException("Verstoßangabe ohne Verstoß");
    }
  }

  public static Verstossangabe einheitlich(Verstossart verstoss) {
    return new Verstossangabe(Optional.of(verstoss), Optional.of(verstoss));
  }
}
