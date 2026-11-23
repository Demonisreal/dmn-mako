package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.time.Clock;
import java.time.Instant;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class DateiAblegen {

  private final Ausgaenge ausgaenge;
  private final Clock uhr;

  DateiAblegen(Ausgaenge ausgaenge, Clock uhr) {
    this.ausgaenge = ausgaenge;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void ablegen(DateiZumVersand datei) {
    ausgaenge.anlegen(datei, Instant.now(uhr));
  }
}
