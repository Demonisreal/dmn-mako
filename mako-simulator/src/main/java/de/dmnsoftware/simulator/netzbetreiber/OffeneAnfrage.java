package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Endantwort;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import java.time.Instant;
import java.util.Optional;

sealed interface OffeneAnfrage {

  Anmeldung anmeldung();

  Antwortmodus modus();

  record WartetAufAltlieferant(
      Beendigungsanfrage anfrage, Optional<Instant> frist, Antwortmodus modus)
      implements OffeneAnfrage {

    @Override
    public Anmeldung anmeldung() {
      return anfrage.anmeldung();
    }
  }

  record Zurueckgehalten(
      Endantwort endantwort, Optional<String> altlieferant, Instant freigabe, Antwortmodus modus)
      implements OffeneAnfrage {

    @Override
    public Anmeldung anmeldung() {
      return endantwort.anmeldung();
    }
  }
}
