package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.util.List;

public final class Nachrichtenschreiber {

  private final UtilmdSchreiber utilmd = new UtilmdSchreiber();
  private final MsconsSchreiber mscons;
  private final AperakSchreiber aperak = new AperakSchreiber();
  private final ContrlSchreiber contrl = new ContrlSchreiber();

  public Nachrichtenschreiber(Trennzeichen trennzeichen) {
    this.mscons = new MsconsSchreiber(trennzeichen.dezimal());
  }

  public List<Segment> schreiben(Nachricht nachricht) {
    return switch (nachricht) {
      case Utilmd u -> utilmd.schreiben(u);
      case Mscons m -> mscons.schreiben(m);
      case Aperak a -> aperak.schreiben(a);
      case Contrl c -> contrl.schreiben(c);
    };
  }
}
