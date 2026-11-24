package de.dmnsoftware.mako.plattform;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.modulith.events.AbandonPolicy;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.modulith.events.support.EventExternalizerModuleListener;
import org.springframework.scheduling.annotation.Scheduled;

class Neuzustellung implements AbandonPolicy {

  private static final Logger log = LoggerFactory.getLogger(Neuzustellung.class);

  @ConfigurationProperties("mako.ereignisse.neuzustellung")
  record Einstellungen(
      @DefaultValue("1m") Duration takt,
      @DefaultValue("2m") Duration alter,
      @DefaultValue("1m") Duration grundabstand,
      @DefaultValue("5") int hoechstversuche) {

    Einstellungen {
      if (hoechstversuche < 1) {
        throw new IllegalArgumentException("Mindestens ein Zustellversuch");
      }
    }
  }

  private static final Duration HOECHSTER_ABSTAND = Duration.ofMinutes(30);
  private static final String EXTERNALISIERUNG =
      EventExternalizerModuleListener.class.getName() + ".";

  private final FailedEventPublications gescheiterte;
  private final AufgegebeneEreignisse aufgegebene;
  private final Einstellungen einstellungen;
  private final Duration externalisierungAufgebenNach;
  private final MeterRegistry messwerte;
  private final Clock uhr;

  Neuzustellung(
      FailedEventPublications gescheiterte,
      AufgegebeneEreignisse aufgegebene,
      Einstellungen einstellungen,
      Duration externalisierungAufgebenNach,
      MeterRegistry messwerte,
      Clock uhr) {
    this.gescheiterte = gescheiterte;
    this.aufgegebene = aufgegebene;
    this.einstellungen = einstellungen;
    this.externalisierungAufgebenNach = externalisierungAufgebenNach;
    this.messwerte = messwerte;
    this.uhr = uhr;
  }

  @Scheduled(
      initialDelayString = "${mako.ereignisse.neuzustellung.takt:1m}",
      fixedDelayString = "${mako.ereignisse.neuzustellung.takt:1m}")
  void zustellen() {
    var jetzt = uhr.instant();
    gescheiterte.resubmit(
        ResubmissionOptions.defaults()
            .withMinAge(einstellungen.alter())
            .withFilter(publikation -> faellig(publikation, jetzt)));
  }

  boolean faellig(EventPublication publikation, Instant jetzt) {
    var naechste =
        publikation.getLastPublicationDate().plus(abstand(publikation.getCompletionAttempts()));
    return !naechste.isAfter(jetzt);
  }

  Duration abstand(int versuche) {
    var abstand = einstellungen.grundabstand();
    for (int i = 1; i < versuche && abstand.compareTo(HOECHSTER_ABSTAND) < 0; i++) {
      abstand = abstand.multipliedBy(2);
    }
    return abstand.compareTo(HOECHSTER_ABSTAND) < 0 ? abstand : HOECHSTER_ABSTAND;
  }

  @Override
  public Decision shouldAbandon(EventPublication publikation) {
    int versuche = publikation.getCompletionAttempts() + 1;
    var aufgeben =
        externalisierung(publikation)
            ? !publikation
                .getPublicationDate()
                .plus(externalisierungAufgebenNach)
                .isAfter(uhr.instant())
            : versuche >= einstellungen.hoechstversuche();
    if (!aufgeben) {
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

  private static boolean externalisierung(EventPublication publikation) {
    return publikation instanceof TargetEventPublication ziel
        && ziel.getTargetIdentifier().getValue().startsWith(EXTERNALISIERUNG);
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
