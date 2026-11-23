package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.util.List;

public record Abdeckung(Zeitreihe zeitreihe, List<Zeitraum> zeitraeume) {

  public Abdeckung {
    zeitraeume = List.copyOf(zeitraeume);
  }
}
