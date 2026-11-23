package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public record Zeittabelle(List<Abschnitt> abschnitte) {

  public record Abschnitt(Instant beginn, Instant ende, boolean sommerzeit) {

    public Abschnitt {
      if (!beginn.isBefore(ende)) {
        throw new IllegalArgumentException("Abschnitt endet nicht nach seinem Beginn");
      }
    }
  }

  public Zeittabelle {
    abschnitte = abschnitte.stream().sorted(Comparator.comparing(Abschnitt::beginn)).toList();
    for (int i = 1; i < abschnitte.size(); i++) {
      if (!abschnitte.get(i - 1).ende().equals(abschnitte.get(i).beginn())) {
        throw new IllegalArgumentException(
            "Zeittabelle hat eine Lücke oder Überlappung bei " + abschnitte.get(i).beginn());
      }
      if (abschnitte.get(i - 1).sommerzeit() == abschnitte.get(i).sommerzeit()) {
        throw new IllegalArgumentException(
            "Zeittabelle wechselt bei " + abschnitte.get(i).beginn() + " nicht die Zeit");
      }
    }
  }

  public Wahrheit sommerzeit(Instant zeitpunkt) {
    return abschnitte.stream()
        .filter(abschnitt ->
            !zeitpunkt.isBefore(abschnitt.beginn()) && zeitpunkt.isBefore(abschnitt.ende()))
        .findFirst()
        .map(abschnitt -> Wahrheit.von(abschnitt.sommerzeit()))
        .orElse(Wahrheit.UNBEKANNT);
  }
}
