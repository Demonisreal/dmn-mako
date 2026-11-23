package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import java.util.List;

public record Segmentregel(
    String nr,
    String kennung,
    String name,
    List<Statusangabe> status,
    List<Elementregel> elemente,
    String fundstelle) {

  public Segmentregel {
    status = List.copyOf(status);
    elemente = List.copyOf(elemente);
  }
}
