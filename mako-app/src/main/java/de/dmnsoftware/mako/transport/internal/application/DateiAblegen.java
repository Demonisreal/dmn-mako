package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiVersendet;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class DateiAblegen {

  private static final Logger log = LoggerFactory.getLogger(DateiAblegen.class);

  private final Ausgaenge ausgaenge;
  private final Kanalregeln regeln;
  private final Austausch austausch;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  DateiAblegen(
      Ausgaenge ausgaenge,
      Kanalregeln regeln,
      Austausch austausch,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.ausgaenge = ausgaenge;
    this.regeln = regeln;
    this.austausch = austausch;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void ablegen(DateiZumVersand datei) {
    var jetzt = Instant.now(uhr);
    ausgaenge.anlegen(datei, jetzt);
    var kanal = regeln.fuerEmpfaenger(datei.mandant(), datei.empfaenger());
    if (kanal.isEmpty()) {
      log.warn(
          "Kein Kanal für Empfänger {} von Mandant {}, Auftrag {} bleibt bereit",
          datei.empfaenger(),
          datei.mandant(),
          datei.auftrag());
      return;
    }
    if (!ausgaenge.bereit(datei.auftrag())) {
      return;
    }
    austausch.ablegen(kanal.get().kanal(), datei.dateiname(), datei.inhalt());
    if (ausgaenge.alsVersendet(datei.auftrag(), jetzt)) {
      ereignisse.publishEvent(
          new DateiVersendet(datei.auftrag(), datei.mandant(), datei.dateiname(), jetzt));
    }
  }
}
