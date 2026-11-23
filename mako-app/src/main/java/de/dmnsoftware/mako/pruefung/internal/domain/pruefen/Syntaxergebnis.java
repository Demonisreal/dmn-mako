package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentbaum;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturbefund;
import java.util.List;

public record Syntaxergebnis(
    Segmentbaum baum, List<Strukturbefund> befunde, List<Geschaeftsvorfall> geschaeftsvorfaelle) {

  public Syntaxergebnis {
    befunde = List.copyOf(befunde);
    geschaeftsvorfaelle = List.copyOf(geschaeftsvorfaelle);
  }

  public boolean fehlerfrei() {
    return befunde.isEmpty();
  }
}
