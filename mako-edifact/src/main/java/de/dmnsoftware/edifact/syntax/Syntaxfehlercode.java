package de.dmnsoftware.edifact.syntax;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;

public final class Syntaxfehlercode {

  private record Codes(int uci, int ucm, int ucs, int ucd) {

    int auf(Ebene ebene) {
      return switch (ebene) {
        case UCI -> uci;
        case UCM -> ucm;
        case UCS -> ucs;
        case UCD -> ucd;
      };
    }
  }

  private Syntaxfehlercode() {}

  public static int fuer(Grund grund, Ebene ebene) {
    var codes =
        switch (grund) {
          case UNERWARTETES_ENDE, UNT_FEHLT, PFLICHTANGABE_FEHLT -> new Codes(13, 13, 13, 13);
          case FREIGABE_UNGUELTIG -> new Codes(21, 22, 22, 22);
          case UNGUELTIGES_ZEICHEN -> new Codes(21, 21, 22, 21);
          case UNA_UNGUELTIG -> new Codes(20, 22, 22, 22);
          case SEGMENTKENNUNG_UNGUELTIG -> new Codes(12, 12, 15, 12);
          case SEGMENT_ZU_LANG -> new Codes(16, 39, 16, 39);
          case ZU_VIELE_ELEMENTE, ZU_VIELE_KOMPONENTEN, DATEI_ZU_GROSS, ZU_VIELE_NACHRICHTEN ->
              new Codes(16, 16, 16, 16);
          case NACHRICHT_ZU_GROSS, ZU_VIELE_SEGMENTE -> new Codes(16, 16, 35, 16);
          case ZEICHENSATZ_NICHT_UNTERSTUETZT -> new Codes(2, 12, 15, 12);
          case UNERWARTETES_SEGMENT -> new Codes(16, 13, 15, 12);
          case KEINE_NACHRICHT -> new Codes(32, 13, 13, 13);
          case ZAEHLER_FALSCH -> new Codes(29, 29, 16, 12);
          case REFERENZ_FALSCH -> new Codes(28, 28, 15, 12);
          case WERT_UNGUELTIG -> new Codes(12, 12, 15, 12);
          case DEZIMALZEICHEN_FALSCH -> new Codes(12, 12, 15, 19);
          case EMPFAENGER_FALSCH -> new Codes(7, 12, 15, 12);
          case DUBLETTE -> new Codes(26, 26, 15, 12);
        };
    return codes.auf(ebene);
  }
}
