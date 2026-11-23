package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;

public final class Nachrichtenleser {

  private final Trennzeichen trennzeichen;
  private final UtilmdLeser utilmd;
  private final MsconsLeser mscons;
  private final AperakLeser aperak;
  private final ContrlLeser contrl;

  public Nachrichtenleser(Trennzeichen trennzeichen) {
    this.trennzeichen = trennzeichen;
    this.utilmd = new UtilmdLeser(trennzeichen);
    this.mscons = new MsconsLeser(trennzeichen);
    this.aperak = new AperakLeser(trennzeichen);
    this.contrl = new ContrlLeser(trennzeichen);
  }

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
                  trennzeichen,
                  3,
                  1)
              .mitUnb(rohling.unb())
              .inNachricht(rohling.kopf().referenz(), rohling.unh().segment().element(1), 1);
    };
  }
}
