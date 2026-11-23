package de.dmnsoftware.simulator.app;

import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("simulator")
record SimulatorProperties(Gebiet netzgebiet, Vorgaben verhalten) {

  record Gebiet(String netzbetreiber, @DefaultValue List<Lokation> marktlokationen) {}

  record Lokation(String id, String lieferant, LocalDate seit) {}

  record Vorgaben(
      Aperakmodus aperak,
      Anmeldemodus anmeldung,
      Ablehnungscode ablehnungscode,
      Duration verspaetung,
      Kaputtart kaputt,
      Altlieferantmodus altlieferant) {}

  enum Anmeldemodus {
    NORMAL,
    ABLEHNEN,
    VERSPAETET,
    SCHWEIGEN,
    KAPUTT
  }
}
