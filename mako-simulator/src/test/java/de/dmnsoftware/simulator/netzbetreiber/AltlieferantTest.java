package de.dmnsoftware.simulator.netzbetreiber;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Widerspruch;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Zustimmung;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AltlieferantTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:20:00Z");

  private final Testkennungen kennungen = new Testkennungen(5);

  private final Verhalten verhalten =
      new Verhalten(Aperakmodus.NORMAL, new Normal(), Altlieferantmodus.ZUSTIMMEN);

  private final Altlieferant altlieferant = new Altlieferant(verhalten);

  private final Beendigungsanfrage anfrage =
      new Beendigungsanfrage(
          "NB7",
          new Anmeldung(
              "V1",
              kennungen.malo().id(),
              LocalDate.of(2026, 11, 25),
              kennungen.codenummer().id(),
              Instant.parse("2026-11-23T09:15:00Z")),
          LocalDate.of(2026, 11, 23),
          kennungen.codenummer().id());

  @Test
  void stimmtZumAngefragtenTerminZu() {
    assertThat(altlieferant.beantworte(anfrage, JETZT))
        .contains(new Zustimmung("NB7", "A36", JETZT));
  }

  @Test
  void widersprichtWegenVertragsbindung() {
    verhalten.umschalten(Altlieferantmodus.WIDERSPRECHEN);

    assertThat(altlieferant.beantworte(anfrage, JETZT))
        .contains(new Widerspruch("NB7", "A35", JETZT));
  }

  @Test
  void schweigt() {
    verhalten.umschalten(Altlieferantmodus.SCHWEIGEN);

    assertThat(altlieferant.beantworte(anfrage, JETZT)).isEmpty();
  }
}
