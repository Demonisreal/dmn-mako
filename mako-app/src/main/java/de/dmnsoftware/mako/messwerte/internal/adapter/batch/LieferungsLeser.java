package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import de.dmnsoftware.mako.messwerte.internal.application.Postenlesung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsleser;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

@Component
class LieferungsLeser implements ItemProcessor<Posten, Postenlesung> {

  private final Nachrichten nachrichten;
  private final Lieferungsleser lieferungsleser;
  private final Nachrichtenleser leser = new Nachrichtenleser(Trennzeichen.STANDARD);

  LieferungsLeser(Nachrichten nachrichten, Lieferungsleser lieferungsleser) {
    this.nachrichten = nachrichten;
    this.lieferungsleser = lieferungsleser;
  }

  @Override
  public Postenlesung process(Posten posten) {
    var rohling = nachrichten.rohling(posten.mandant(), posten.nachricht());
    Leseergebnis lesung;
    try {
      lesung =
          leser.lesen(rohling) instanceof Mscons mscons
              ? lieferungsleser.lesen(
                  mscons, posten.mandant(), posten.nachricht(), posten.interchange())
              : new Leseergebnis.Unverwertbar(Abweisungsgrund.UNVERWERTBAR, "keine MSCONS");
    } catch (EdifactSyntaxFehler | IllegalArgumentException fehler) {
      lesung = new Leseergebnis.Unverwertbar(Abweisungsgrund.UNVERWERTBAR, fehler.getMessage());
    }
    return new Postenlesung(posten, lesung);
  }
}
