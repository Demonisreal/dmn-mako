package de.dmnsoftware.simulator.app;

import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Duration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/verhalten")
class VerhaltenController {

  record Aenderung(
      Aperakmodus aperak,
      SimulatorProperties.Anmeldemodus anmeldung,
      Ablehnungscode ablehnungscode,
      Duration verspaetung,
      Kaputtart kaputt,
      Altlieferantmodus altlieferant) {}

  record Stand(
      Aperakmodus aperak,
      SimulatorProperties.Anmeldemodus anmeldung,
      Altlieferantmodus altlieferant) {}

  private final Verhalten verhalten;

  VerhaltenController(Verhalten verhalten) {
    this.verhalten = verhalten;
  }

  @GetMapping
  Stand stand() {
    var anmeldung =
        switch (verhalten.anmeldung()) {
          case Antwortmodus.Normal _ -> SimulatorProperties.Anmeldemodus.NORMAL;
          case Antwortmodus.Ablehnen _ -> SimulatorProperties.Anmeldemodus.ABLEHNEN;
          case Antwortmodus.Verspaetet _ -> SimulatorProperties.Anmeldemodus.VERSPAETET;
          case Antwortmodus.Schweigen _ -> SimulatorProperties.Anmeldemodus.SCHWEIGEN;
          case Antwortmodus.Kaputt _ -> SimulatorProperties.Anmeldemodus.KAPUTT;
        };
    return new Stand(verhalten.aperak(), anmeldung, verhalten.altlieferant());
  }

  @PutMapping
  Stand umschalten(@RequestBody Aenderung aenderung) {
    if (aenderung.aperak() != null) {
      verhalten.umschalten(aenderung.aperak());
    }
    if (aenderung.anmeldung() != null) {
      verhalten.umschalten(
          SimulatorConfig.antwortmodus(
              aenderung.anmeldung(),
              aenderung.ablehnungscode() == null ? Ablehnungscode.A07 : aenderung.ablehnungscode(),
              aenderung.verspaetung() == null ? Duration.ofMinutes(30) : aenderung.verspaetung(),
              aenderung.kaputt() == null ? Kaputtart.SYNTAX : aenderung.kaputt()));
    }
    if (aenderung.altlieferant() != null) {
      verhalten.umschalten(aenderung.altlieferant());
    }
    return stand();
  }
}
