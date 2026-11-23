package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record Fehlerort(String bezeichnung, Optional<String> original) {

  static final int HOECHSTENS = 512;

  public Fehlerort(String bezeichnung) {
    this(bezeichnung, Optional.empty());
  }

  public List<String> teile() {
    List<String> teile = new ArrayList<>();
    teile.add(gekuerzt(bezeichnung));
    original.map(Fehlerort::gekuerzt).ifPresent(teile::add);
    return teile;
  }

  static String gekuerzt(String text) {
    if (text.length() <= HOECHSTENS) {
      return text;
    }
    int ende = text.lastIndexOf(' ', HOECHSTENS);
    return text.substring(0, ende > 0 ? ende : HOECHSTENS);
  }
}
