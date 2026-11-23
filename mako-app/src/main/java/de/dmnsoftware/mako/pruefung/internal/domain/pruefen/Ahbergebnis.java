package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import java.util.List;

public record Ahbergebnis(Pruefbefund kopf, List<Vorfallergebnis> vorfaelle) {

  public Ahbergebnis {
    vorfaelle = List.copyOf(vorfaelle);
  }
}
