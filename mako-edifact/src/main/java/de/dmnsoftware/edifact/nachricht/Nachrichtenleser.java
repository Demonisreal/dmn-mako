package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;

public final class Nachrichtenleser {

  private final UtilmdLeser utilmd = new UtilmdLeser();
  private final MsconsLeser mscons = new MsconsLeser();
  private final AperakLeser aperak = new AperakLeser();
  private final ContrlLeser contrl = new ContrlLeser();

  public Nachricht lesen(Nachrichtenrohling rohling) {
    var typ = rohling.kopf().kennung().typ();
    return switch (typ) {
      case "UTILMD" -> utilmd.lesen(rohling);
      case "MSCONS" -> mscons.lesen(rohling);
      case "APERAK" -> aperak.lesen(rohling);
      case "CONTRL" -> contrl.lesen(rohling);
      default ->
          throw new EdifactSyntaxFehler(
                  Grund.WERT_UNGUELTIG,
                  "Nachrichtentyp ist nicht abgebildet",
                  rohling.unh(),
                  rohling.trennzeichen(),
                  3,
                  1)
              .mitUnb(rohling.unb())
              .inNachricht(rohling.kopf().referenz(), rohling.unh().segment().element(1), 1);
    };
  }
}
