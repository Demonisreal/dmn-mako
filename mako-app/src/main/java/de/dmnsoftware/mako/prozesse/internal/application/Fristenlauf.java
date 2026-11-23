package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class Fristenlauf {

  private static final int JE_LAUF = 200;

  private final Fristensuche suche;
  private final FristBearbeiten bearbeiten;
  private final Clock uhr;

  Fristenlauf(Fristensuche suche, FristBearbeiten bearbeiten, Clock uhr) {
    this.suche = suche;
    this.bearbeiten = bearbeiten;
    this.uhr = uhr;
  }

  public int durchlaufen() {
    var jetzt = Instant.now(uhr);
    int bearbeitet = 0;
    for (var treffer : suche.faellig(jetzt, JE_LAUF)) {
      if (Mandantenkontext.mit(
          treffer.mandant(), () -> bearbeiten.bearbeite(treffer.frist(), jetzt))) {
        bearbeitet++;
      }
    }
    for (var treffer : suche.zuErinnern(jetzt, JE_LAUF)) {
      if (Mandantenkontext.mit(
          treffer.mandant(), () -> bearbeiten.bearbeite(treffer.frist(), jetzt))) {
        bearbeitet++;
      }
    }
    return bearbeitet;
  }
}
