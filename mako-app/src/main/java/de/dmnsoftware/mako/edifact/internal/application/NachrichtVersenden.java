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
  private final Mandantenregeln regeln;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  NachrichtVersenden(
      Interchanges interchanges,
      Mandantenregeln regeln,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.interchanges = interchanges;
    this.regeln = regeln;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void versenden(NachrichtZumVersand auftrag) {
    var jetzt = Instant.now(uhr);
    var vorschlag = auftrag.umschlag().absender();
    var absender = Ausgangsdatei.absender(vorschlag, regeln.marktpartner(auftrag.mandant()));
    var referenz = interchanges.naechsteDatenaustauschreferenz();
    var datei =
        Ausgangsdatei.fuer(auftrag, absender, referenz, jetzt.truncatedTo(ChronoUnit.MINUTES));
    if (interchanges.ausgangAnlegen(
        UUID.randomUUID(),
        auftrag.mandant(),
        auftrag.auftrag(),
        absender.id(),
        auftrag.umschlag().empfaenger().id(),
        referenz,
        jetzt)) {
      ereignisse.publishEvent(datei);
    }
  }
}
