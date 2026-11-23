package de.dmnsoftware.mako.plattform;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.modulith.events.AbandonPolicy;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.scheduling.annotation.Scheduled;

class Neuzustellung implements AbandonPolicy {

  private static final Logger log = LoggerFactory.getLogger(Neuzustellung.class);

  @ConfigurationProperties("mako.ereignisse.neuzustellung")
  record Einstellungen(
      @DefaultValue("1m") Duration takt,
      @DefaultValue("2m") Duration alter,
      @DefaultValue("5") int hoechstversuche) {

    Einstellungen {
      if (hoechstversuche < 1) {
        throw new IllegalArgumentException("Mindestens ein Zustellversuch");
      }
    }
  }

  private final FailedEventPublications gescheiterte;
  private final AufgegebeneEreignisse aufgegebene;
  private final Einstellungen einstellungen;
  private final MeterRegistry messwerte;

  Neuzustellung(
      FailedEventPublications gescheiterte,
      AufgegebeneEreignisse aufgegebene,
      Einstellungen einstellungen,
      MeterRegistry messwerte) {
    this.gescheiterte = gescheiterte;
    this.aufgegebene = aufgegebene;
    this.einstellungen = einstellungen;
    this.messwerte = messwerte;
  }

  @Scheduled(
      initialDelayString = "${mako.ereignisse.neuzustellung.takt:1m}",
      fixedDelayString = "${mako.ereignisse.neuzustellung.takt:1m}")
  void zustellen() {
    gescheiterte.resubmit(ResubmissionOptions.defaults().withMinAge(einstellungen.alter()));
  }

  @Override
  public Decision shouldAbandon(EventPublication publikation) {
    int versuche = publikation.getCompletionAttempts() + 1;
    if (versuche < einstellungen.hoechstversuche()) {
      return Decision.DEFAULT;
    }
    aufgegebene.sichern(publikation.getIdentifier(), versuche);
    log.error(
        "Ereignis {} vom Typ {} nach {} Zustellversuchen aufgegeben",
        publikation.getIdentifier(),
        publikation.getEvent().getClass().getSimpleName(),
        versuche);
    messwerte.counter("mako.ereignisse.aufgegeben", "listener", listener(publikation)).increment();
    return Decision.ABANDON;
  }

  private static String listener(EventPublication publikation) {
    if (!(publikation instanceof TargetEventPublication ziel)) {
      return publikation.getEvent().getClass().getSimpleName();
    }
    var kennung = ziel.getTargetIdentifier().getValue();
    var ohneParameter =
        kennung.contains("(") ? kennung.substring(0, kennung.indexOf('(')) : kennung;
    int methode = ohneParameter.lastIndexOf('.');
    if (methode < 0) {
      return kennung;
    }
    var klasse = ohneParameter.substring(0, methode);
    var einfacheKlasse =
        klasse.substring(Math.max(klasse.lastIndexOf('.'), klasse.lastIndexOf('$')) + 1);
    return einfacheKlasse + ohneParameter.substring(methode);
  }
}
