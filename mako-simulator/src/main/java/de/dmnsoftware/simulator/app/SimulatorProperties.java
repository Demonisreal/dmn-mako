package de.dmnsoftware.simulator.app;

import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("simulator")
record SimulatorProperties(
    Gebiet netzgebiet,
    Vorgaben verhalten,
    @DefaultValue Austausch austausch,
    String messstellenbetreiber,
    String fremdlieferant) {

  record Gebiet(String netzbetreiber, @DefaultValue List<Lokation> marktlokationen) {}

  record Lokation(String id, String melo, String lieferant, LocalDate seit) {}

  record Austausch(
      Path verzeichnis,
      @DefaultValue("2s") Duration takt,
      @DefaultValue("20") int abholung,
      @DefaultValue("32MB") DataSize hoechstgroesse,
      @DefaultValue List<String> erreichbar) {}

  record Vorgaben(
      Aperakmodus aperak,
      Anmeldemodus anmeldung,
      Ablehnungscode ablehnungscode,
      Duration verspaetung,
      Kaputtart kaputt,
      Altlieferantmodus altlieferant,
      @DefaultValue("BEACHTEN") Widerspruchsmodus widerspruch) {}

  enum Anmeldemodus {
    NORMAL,
    ABLEHNEN,
    VERSPAETET,
    SCHWEIGEN,
    KAPUTT
  }
}
