package de.dmnsoftware.mako.pruefung.internal.domain.version;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.util.List;
import java.util.Optional;

public record Pruefidentifikatoren(List<Pidangabe> angaben) {

  public Pruefidentifikatoren {
    angaben = List.copyOf(angaben);
  }

  public Optional<Pidangabe> angabe(String typ, Pruefidentifikator pid) {
    return angaben.stream()
        .filter(angabe -> angabe.typ().equals(typ) && angabe.pid().equals(pid))
        .findFirst();
  }
}
