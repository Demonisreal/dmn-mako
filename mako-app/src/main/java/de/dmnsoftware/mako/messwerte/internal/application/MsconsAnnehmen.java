package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class MsconsAnnehmen {

  private final Importposten importposten;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  MsconsAnnehmen(Importposten importposten, ApplicationEventPublisher ereignisse, Clock uhr) {
    this.importposten = importposten;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void geprueft(NachrichtGeprueft geprueft) {
    if (!geprueft.typ().equals("MSCONS") || geprueft.verarbeitbar().isEmpty()) {
      return;
    }
    Optional<Abweisungsgrund> abgewiesen =
        geprueft.verarbeitbar().size() > 1
            ? Optional.of(Abweisungsgrund.MEHRERE_GESCHAEFTSVORFAELLE)
            : Optional.empty();
    var angelegt =
        importposten.anlegen(
            new Neuerposten(
                geprueft.mandant(),
                geprueft.nachricht(),
                geprueft.interchange(),
                geprueft.verarbeitbar().getFirst().pruefidentifikator(),
                abgewiesen,
                Instant.now(uhr)));
    if (angelegt && abgewiesen.isPresent()) {
      ereignisse.publishEvent(
          new MesswertlieferungAbgewiesen(
              UUID.randomUUID(),
              geprueft.mandant(),
              geprueft.nachricht(),
              abgewiesen.get(),
              Optional.empty()));
    }
  }
}
