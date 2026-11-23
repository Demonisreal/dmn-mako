package de.dmnsoftware.mako.edifact.internal.domain;

import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.util.Optional;

public final class Contrlbezug {

  private Contrlbezug() {}

  public static Optional<Contrl.Uebertragungsdateiantwort> aus(
      Einlesung.Gelesen gelesen, Nachrichtenausschnitt ausschnitt) {
    if (!ausschnitt.kennung().typ().equals("CONTRL")) {
      return Optional.empty();
    }
    try {
      var rohling =
          Eingangsleser.rohling(
              gelesen.kopfdaten(), gelesen.kopf().referenz(), ausschnitt.rohdaten());
      return new Nachrichtenleser(Trennzeichen.STANDARD).lesen(rohling) instanceof Contrl contrl
          ? Optional.of(contrl.antwort())
          : Optional.empty();
    } catch (EdifactSyntaxFehler | IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
