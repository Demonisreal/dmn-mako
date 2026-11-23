package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.transport.api.DateiVersendet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class VersandMelden {

  private final Interchanges interchanges;
  private final ApplicationEventPublisher ereignisse;

  VersandMelden(Interchanges interchanges, ApplicationEventPublisher ereignisse) {
    this.interchanges = interchanges;
    this.ereignisse = ereignisse;
  }

  @ApplicationModuleListener
  void versendet(DateiVersendet datei) {
    interchanges
        .alsVersendet(datei.mandant(), datei.auftrag(), datei.versendetUm())
        .ifPresent(ausgehend ->
            ereignisse.publishEvent(
                new NachrichtVersendet(
                    datei.auftrag(),
                    datei.mandant(),
                    ausgehend.interchange(),
                    ausgehend.referenz(),
                    datei.dateiname(),
                    datei.versendetUm())));
  }
}
