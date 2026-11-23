package de.dmnsoftware.mako.edifact.internal.domain;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import java.util.List;
import java.util.Optional;

public record Nachrichtenausschnitt(
    int position,
    Nachrichtenkennung kennung,
    String referenz,
    Optional<String> dokumentennummer,
    byte[] rohdaten,
    List<GelesenerGeschaeftsvorfall> geschaeftsvorfaelle) {

  public Nachrichtenausschnitt {
    geschaeftsvorfaelle = List.copyOf(geschaeftsvorfaelle);
  }

  public String kennungAlsText() {
    return String.join(
        ":",
        kennung.typ(),
        kennung.version(),
        kennung.freigabe(),
        kennung.organisation(),
        kennung.anwendungscode());
  }
}
