package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public sealed interface Anforderung {

  record Bedingung(BedingungsId id) implements Anforderung {}

  record Paketzaehlung(Paketmerkmal merkmal) implements Anforderung {}

  record GenauEine(List<List<Anforderung>> alternativen) implements Anforderung {

    public GenauEine {
      alternativen = alternativen.stream().map(List::copyOf).toList();
      if (alternativen.size() < 2) {
        throw new IllegalArgumentException("GenauEine braucht mindestens zwei Alternativen");
      }
    }
  }
}
