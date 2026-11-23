package de.dmnsoftware.mako.messwerte.internal.adapter;

import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class Messwertmetriken {

  private final MeterRegistry registry;

  Messwertmetriken(MeterRegistry registry) {
    this.registry = registry;
  }

  @EventListener
  void importiert(MesswerteImportiert importiert) {
    registry.counter("mako.messwerte.importiert", "art", importiert.art().name()).increment();
  }

  @EventListener
  void abgewiesen(MesswertlieferungAbgewiesen abgewiesen) {
    registry.counter("mako.messwerte.abgewiesen", "grund", abgewiesen.grund().name()).increment();
  }
}
