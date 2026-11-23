package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public sealed interface Anforderung {

  record Bedingung(BedingungsId id) implements Anforderung {}

  record Paketzaehlung(Paketmerkmal merkmal) implements Anforderung {}

  record Auswahl(Verknuepfung art, List<Zweig> zweige) implements Anforderung {

    public Auswahl {
      zweige = List.copyOf(zweige);
      if (zweige.isEmpty() || art == Verknuepfung.EINZIG && zweige.size() != 1) {
        throw new IllegalArgumentException("Auswahl passt nicht zur Verknüpfung");
      }
    }
  }

  record GenauEine(List<List<Anforderung>> alternativen) implements Anforderung {

    public GenauEine {
      alternativen = alternativen.stream().map(List::copyOf).toList();
      if (alternativen.size() < 2) {
        throw new IllegalArgumentException("GenauEine braucht mindestens zwei Alternativen");
      }
    }
  }
}
