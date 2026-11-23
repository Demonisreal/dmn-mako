package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import java.util.List;

public record Elementregel(
    String de,
    int vorkommen,
    String name,
    List<Operandangabe> operanden,
    List<Coderegel> codes,
    String fundstelle) {

  public Elementregel {
    operanden = List.copyOf(operanden);
    codes = List.copyOf(codes);
  }

  int zeilen() {
    return Math.max(1, codes.size());
  }
}
