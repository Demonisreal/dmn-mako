package de.dmnsoftware.simulator.app;

import de.dmnsoftware.simulator.postfach.Postfach;
import de.dmnsoftware.simulator.schale.Schale;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;

class Takt {

  private final Schale schale;
  private final Postfach postfach;
  private final int abholung;
  private final Clock clock;
  private final AtomicBoolean laeuft = new AtomicBoolean();

  Takt(Schale schale, Postfach postfach, int abholung, Clock clock) {
    this.schale = schale;
    this.postfach = postfach;
    this.abholung = abholung;
    this.clock = clock;
  }

  @Scheduled(
      initialDelayString = "${simulator.austausch.takt:2s}",
      fixedRateString = "${simulator.austausch.takt:2s}")
  void takt() {
    if (!laeuft.compareAndSet(false, true)) {
      return;
    }
    try {
      laufen();
    } finally {
      laeuft.set(false);
    }
  }

  void laufen() {
    var jetzt = Instant.now(clock);
    var dateien = new ArrayList<Postfach.Datei>();
    for (var datei : postfach.abholen(abholung)) {
      dateien.addAll(schale.verarbeite(datei, jetzt));
    }
    dateien.addAll(schale.tick(jetzt));
    dateien.forEach(datei -> postfach.ablegen(datei.name(), datei.inhalt()));
  }
}
