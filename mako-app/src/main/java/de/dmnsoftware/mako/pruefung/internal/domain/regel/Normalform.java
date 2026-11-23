package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public record Normalform(Verknuepfung art, List<Zweig> zweige) {

  public static final Normalform IMMER =
      new Normalform(Verknuepfung.EINZIG, List.of(new Zweig(Bedingungsausdruck.IMMER, List.of())));

  public Normalform {
    zweige = List.copyOf(zweige);
    if (zweige.isEmpty() || art == Verknuepfung.EINZIG && zweige.size() != 1) {
      throw new IllegalArgumentException("Normalform passt nicht zur Verknüpfung");
    }
  }

  public Zweig einziger() {
    if (art != Verknuepfung.EINZIG) {
      throw new IllegalStateException("Normalform hat mehrere Zweige");
    }
    return zweige.getFirst();
  }
}
