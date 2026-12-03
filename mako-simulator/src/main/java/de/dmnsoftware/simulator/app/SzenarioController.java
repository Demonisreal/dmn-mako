package de.dmnsoftware.simulator.app;

import de.dmnsoftware.simulator.postfach.Postfach;
import de.dmnsoftware.simulator.schale.Schale;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/szenarien")
class SzenarioController {

  record Fremdanmeldung(String malo, LocalDate beginn, String lieferant) {}

  record Ergebnis(int dateien) {}

  private final Schale schale;
  private final ObjectProvider<Postfach> postfach;
  private final SimulatorProperties properties;
  private final Clock clock;

  SzenarioController(
      Schale schale,
      ObjectProvider<Postfach> postfach,
      SimulatorProperties properties,
      Clock clock) {
    this.schale = schale;
    this.postfach = postfach;
    this.properties = properties;
    this.clock = clock;
  }

  @PostMapping("/fremdanmeldung")
  ResponseEntity<Ergebnis> fremdanmeldung(@RequestBody Fremdanmeldung anmeldung) {
    if (anmeldung.malo() == null || anmeldung.beginn() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "malo und beginn fehlen");
    }
    var lieferant =
        Optional.ofNullable(anmeldung.lieferant())
            .or(() -> Optional.ofNullable(properties.fremdlieferant()))
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "lieferant fehlt"));
    var ablage =
        Optional.ofNullable(postfach.getIfAvailable())
            .orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "kein Austauschverzeichnis"));
    var dateien =
        schale.fremdanmeldung(anmeldung.malo(), anmeldung.beginn(), lieferant, Instant.now(clock));
    dateien.forEach(datei -> ablage.ablegen(datei.name(), datei.inhalt()));
    return ResponseEntity.status(HttpStatus.ACCEPTED).body(new Ergebnis(dateien.size()));
  }
}
