package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.simulator.verhalten.Kaputtart;
import java.time.LocalDate;

public sealed interface Antwort {

  default String empfaenger() {
    return switch (this) {
      case Anerkennung(var anmeldung) -> anmeldung.lieferant();
      case Abweisung(var anmeldung, _) -> anmeldung.lieferant();
      case ExistierendeZuordnung(var anmeldung, _) -> anmeldung.lieferant();
      case Bestaetigung(var anmeldung, _) -> anmeldung.lieferant();
      case Ablehnung(var anmeldung, _) -> anmeldung.lieferant();
      case Beendigungsanfrage anfrage -> anfrage.altlieferant();
      case Beendigung beendigung -> beendigung.altlieferant();
      case Beschaedigt(var antwort, _) -> antwort.empfaenger();
    };
  }

  sealed interface Endantwort extends Antwort {

    Anmeldung anmeldung();
  }

  record Anerkennung(Anmeldung anmeldung) implements Antwort {}

  record Abweisung(Anmeldung anmeldung, String fehlercode) implements Antwort {}

  record ExistierendeZuordnung(Anmeldung anmeldung, String altlieferant) implements Antwort {}

  record Bestaetigung(Anmeldung anmeldung, LocalDate zuordnungsbeginn) implements Endantwort {}

  record Ablehnung(Anmeldung anmeldung, Ablehnungsgrund grund) implements Endantwort {}

  record Beendigungsanfrage(
      String vorgangsnummer,
      Anmeldung anmeldung,
      LocalDate uebertragungstagAnmeldung,
      String altlieferant)
      implements Antwort {}

  record Beendigung(
      String vorgangsnummer, String malo, LocalDate zuordnungsende, String altlieferant)
      implements Antwort {}

  record Beschaedigt(Endantwort antwort, Kaputtart art) implements Antwort {}
}
