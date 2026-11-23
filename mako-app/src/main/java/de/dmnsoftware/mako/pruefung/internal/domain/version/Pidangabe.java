package de.dmnsoftware.mako.pruefung.internal.domain.version;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.util.List;

public record Pidangabe(
    Pruefidentifikator pid,
    String typ,
    String bezeichnung,
    List<String> absender,
    List<String> empfaenger,
    boolean empfaengerLieferant,
    boolean lieferantZuLieferant,
    boolean schablone) {

  public Pidangabe {
    absender = List.copyOf(absender);
    empfaenger = List.copyOf(empfaenger);
  }
}
