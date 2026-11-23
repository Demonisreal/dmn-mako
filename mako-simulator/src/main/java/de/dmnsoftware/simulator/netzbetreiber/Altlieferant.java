package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Widerspruch;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Zustimmung;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Instant;
import java.util.Optional;

public final class Altlieferant {

  private static final String VERTRAG_BEENDET = "A36";

  private static final String VERTRAGSBINDUNG = "A35";

  private final Verhalten verhalten;

  public Altlieferant(Verhalten verhalten) {
    this.verhalten = verhalten;
  }

  public Optional<Beendigungsantwort> beantworte(Beendigungsanfrage anfrage, Instant jetzt) {
    return switch (verhalten.altlieferant()) {
      case ZUSTIMMEN ->
          Optional.of(new Zustimmung(anfrage.vorgangsnummer(), VERTRAG_BEENDET, jetzt));
      case WIDERSPRECHEN ->
          Optional.of(new Widerspruch(anfrage.vorgangsnummer(), VERTRAGSBINDUNG, jetzt));
      case SCHWEIGEN -> Optional.empty();
    };
  }
}
