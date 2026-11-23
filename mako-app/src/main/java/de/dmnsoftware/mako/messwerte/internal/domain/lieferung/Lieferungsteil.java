package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.util.List;

public record Lieferungsteil<W>(
    Zeitreihenschluessel schluessel, String einheit, Zeitraum zeitraum, List<W> werte) {

  public Lieferungsteil {
    werte = List.copyOf(werte);
  }
}
