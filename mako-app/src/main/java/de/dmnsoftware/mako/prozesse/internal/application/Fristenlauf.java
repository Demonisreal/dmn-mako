package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;

@Service
public class Fristenlauf {

  private static final Logger log = LoggerFactory.getLogger(Fristenlauf.class);

  private static final int JE_LAUF = 200;
  private static final int FEHLVERSUCHE_HOECHSTENS = 5;
  private static final Duration GRUNDABSTAND = Duration.ofMinutes(1);
  private static final Duration LAENGSTER_ABSTAND = Duration.ofMinutes(30);

  private static final RetryTemplate KONFLIKTE =
      new RetryTemplate(
          RetryPolicy.builder()
              .includes(ConcurrencyFailureException.class)
              .maxRetries(3)
              .delay(Duration.ofMillis(50))
              .build());

  private final Fristensuche suche;
  private final FristBearbeiten bearbeiten;
  private final Clock uhr;
  private final Counter fehler;

  Fristenlauf(Fristensuche suche, FristBearbeiten bearbeiten, Clock uhr, MeterRegistry messwerte) {
    this.suche = suche;
    this.bearbeiten = bearbeiten;
    this.uhr = uhr;
    this.fehler = messwerte.counter("mako.fristen.fehler");
  }

  public int durchlaufen() {
    var jetzt = Instant.now(uhr);
    int bearbeitet = 0;
    for (var treffer : suche.faellig(jetzt, JE_LAUF)) {
      if (bearbeite(treffer, jetzt)) {
        bearbeitet++;
      }
    }
    for (var treffer : suche.zuErinnern(jetzt, JE_LAUF)) {
      if (bearbeite(treffer, jetzt)) {
        bearbeitet++;
      }
    }
    return bearbeitet;
  }

  private boolean bearbeite(Fristensuche.Treffer treffer, Instant jetzt) {
    try {
      return KONFLIKTE.invoke(() ->
          Mandantenkontext.mit(
              treffer.mandant(), () -> bearbeiten.bearbeite(treffer.frist(), jetzt)));
    } catch (RuntimeException e) {
      fehler.increment();
      log.error("Frist {} für Mandant {} nicht bearbeitet", treffer.frist(), treffer.mandant(), e);
      var fehlversuche = treffer.fehlversuche() + 1;
      var naechsterVersuch =
          fehlversuche < FEHLVERSUCHE_HOECHSTENS
              ? Optional.of(jetzt.plus(abstand(fehlversuche)))
              : Optional.<Instant>empty();
      Mandantenkontext.mit(
          treffer.mandant(),
          () -> bearbeiten.zurueckstellen(treffer.frist(), fehlversuche, naechsterVersuch, jetzt));
      return false;
    }
  }

  private static Duration abstand(int fehlversuche) {
    var abstand = GRUNDABSTAND.multipliedBy(1L << Math.min(fehlversuche - 1, 10));
    return abstand.compareTo(LAENGSTER_ABSTAND) > 0 ? LAENGSTER_ABSTAND : abstand;
  }
}
