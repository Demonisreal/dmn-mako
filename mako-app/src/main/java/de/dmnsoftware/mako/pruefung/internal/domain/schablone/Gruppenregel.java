package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import java.util.List;

public record Gruppenregel(
    String sg, String oeffnet, String name, List<Statusangabe> status, String fundstelle) {

  public Gruppenregel {
    status = List.copyOf(status);
  }
}
