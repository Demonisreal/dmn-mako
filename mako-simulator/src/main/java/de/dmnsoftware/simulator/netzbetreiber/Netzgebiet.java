package de.dmnsoftware.simulator.netzbetreiber;

import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class Netzgebiet {

  private final String netzbetreiber;

  private final Map<String, Marktlokation> marktlokationen = new LinkedHashMap<>();

  private final Set<String> ohneZuordnungsermaechtigung;

  public Netzgebiet(
      String netzbetreiber,
      Collection<Marktlokation> marktlokationen,
      Set<String> ohneZuordnungsermaechtigung) {
    this.netzbetreiber = netzbetreiber;
    for (var malo : marktlokationen) {
      if (this.marktlokationen.putIfAbsent(malo.id(), malo) != null) {
        throw new IllegalArgumentException(malo.id() + " steht doppelt im Netzgebiet");
      }
    }
    this.ohneZuordnungsermaechtigung = Set.copyOf(ohneZuordnungsermaechtigung);
  }

  public String netzbetreiber() {
    return netzbetreiber;
  }

  public Optional<Marktlokation> marktlokation(String id) {
    return Optional.ofNullable(marktlokationen.get(id));
  }

  public boolean zuordnungsermaechtigt(String lieferant) {
    return !ohneZuordnungsermaechtigung.contains(lieferant);
  }

  void zuordnen(String malo, String lieferant, LocalDate seit) {
    marktlokationen.computeIfPresent(
        malo,
        (id, alt) ->
            new Marktlokation(
                id, Optional.of(new Zuordnung(lieferant, seit)), alt.inMarktkommunikation()));
  }
}
