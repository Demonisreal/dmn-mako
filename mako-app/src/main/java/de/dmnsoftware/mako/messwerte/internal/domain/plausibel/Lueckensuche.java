package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public final class Lueckensuche {

  private Lueckensuche() {}

  public static List<Zeitraum> vereinigen(Collection<Zeitraum> zeitraeume) {
    var vereinigt = new ArrayList<Zeitraum>();
    zeitraeume.stream()
        .sorted(Comparator.comparing(Zeitraum::beginn))
        .forEach(zeitraum -> {
          if (!vereinigt.isEmpty() && !vereinigt.getLast().ende().isBefore(zeitraum.beginn())) {
            var letzter = vereinigt.removeLast();
            var ende = letzter.ende().isAfter(zeitraum.ende()) ? letzter.ende() : zeitraum.ende();
            vereinigt.add(new Zeitraum(letzter.beginn(), ende));
          } else {
            vereinigt.add(zeitraum);
          }
        });
    return List.copyOf(vereinigt);
  }

  public static List<Zeitraum> luecken(Collection<Zeitraum> abdeckung) {
    var vereinigt = vereinigen(abdeckung);
    var luecken = new ArrayList<Zeitraum>();
    for (int i = 1; i < vereinigt.size(); i++) {
      luecken.add(new Zeitraum(vereinigt.get(i - 1).ende(), vereinigt.get(i).beginn()));
    }
    return List.copyOf(luecken);
  }

  public static boolean geschlossen(Zeitraum luecke, Collection<Zeitraum> abdeckung) {
    return vereinigen(abdeckung).stream().anyMatch(zeitraum -> zeitraum.enthaelt(luecke));
  }
}
