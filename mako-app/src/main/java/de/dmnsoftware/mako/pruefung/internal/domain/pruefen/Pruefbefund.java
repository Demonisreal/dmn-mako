package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import java.util.List;

public record Pruefbefund(List<Verstoss> verstoesse, List<NichtGeprueft> nichtGeprueft) {

  public Pruefbefund {
    verstoesse = List.copyOf(verstoesse);
    nichtGeprueft = List.copyOf(nichtGeprueft);
  }

  public boolean fehlerfrei() {
    return verstoesse.isEmpty();
  }
}
