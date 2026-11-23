package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import java.util.List;

public record Antwortregeln(ErcZuordnung erc, List<Toleranzfenster> fristtoleranz) {

  public Antwortregeln {
    fristtoleranz = List.copyOf(fristtoleranz);
  }
}
