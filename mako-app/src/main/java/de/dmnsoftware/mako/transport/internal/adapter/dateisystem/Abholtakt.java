package de.dmnsoftware.mako.transport.internal.adapter.dateisystem;

import de.dmnsoftware.mako.transport.internal.application.DateienAbholen;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;

public class Abholtakt {

  private final DateienAbholen abholen;
  private final AtomicBoolean laeuft = new AtomicBoolean();

  public Abholtakt(DateienAbholen abholen) {
    this.abholen = abholen;
  }

  @Scheduled(
      initialDelayString = "${mako.transport.takt:2s}",
      fixedRateString = "${mako.transport.takt:2s}")
  void abholen() {
    if (!laeuft.compareAndSet(false, true)) {
      return;
    }
    try {
      abholen.abholen();
    } finally {
      laeuft.set(false);
    }
  }
}
