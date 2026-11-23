package de.dmnsoftware.mako.pruefung.internal.domain.version;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortregeln;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

public record Formatversion(
    LocalDate gueltigAb,
    Regelstand regelstand,
    Map<String, Nachrichtenkennung> kennungen,
    Map<String, Nachrichtenregeln> regeln,
    Pruefidentifikatoren pruefidentifikatoren,
    Antwortregeln antwort) {

  public Formatversion {
    kennungen = Map.copyOf(kennungen);
    regeln = Map.copyOf(regeln);
  }

  public boolean kennt(Nachrichtenkennung kennung) {
    return kennungen.containsValue(kennung);
  }

  public Optional<Nachrichtenregeln> regeln(String typ) {
    return Optional.ofNullable(regeln.get(typ));
  }
}
