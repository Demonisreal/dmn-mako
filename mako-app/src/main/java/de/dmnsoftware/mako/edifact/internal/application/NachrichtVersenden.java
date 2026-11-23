package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.mako.edifact.api.NachrichtZumVersand;
import de.dmnsoftware.mako.edifact.internal.domain.Ausgangsdatei;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class NachrichtVersenden {

  private final Interchanges interchanges;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  NachrichtVersenden(Interchanges interchanges, ApplicationEventPublisher ereignisse, Clock uhr) {
    this.interchanges = interchanges;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void versenden(NachrichtZumVersand auftrag) {
    var jetzt = Instant.now(uhr);
    var referenz = interchanges.naechsteDatenaustauschreferenz();
    var datei = Ausgangsdatei.fuer(auftrag, referenz, jetzt.truncatedTo(ChronoUnit.MINUTES));
    var umschlag = auftrag.umschlag();
    if (interchanges.ausgangAnlegen(
        UUID.randomUUID(),
        auftrag.mandant(),
        auftrag.auftrag(),
        umschlag.absender().id(),
        umschlag.empfaenger().id(),
        referenz,
        jetzt)) {
      ereignisse.publishEvent(datei);
    }
  }
}
