package de.dmnsoftware.mako.pruefung.internal.domain.version;

import java.util.Comparator;
import java.util.List;

public record Regelwerk(List<Formatversion> versionen) {

  public Regelwerk {
    versionen = versionen.stream().sorted(Comparator.comparing(Formatversion::gueltigAb)).toList();
    for (int i = 1; i < versionen.size(); i++) {
      if (versionen.get(i).gueltigAb().equals(versionen.get(i - 1).gueltigAb())) {
        throw new IllegalArgumentException(
            "Zwei Formatversionen gelten ab " + versionen.get(i).gueltigAb());
      }
    }
  }
}
