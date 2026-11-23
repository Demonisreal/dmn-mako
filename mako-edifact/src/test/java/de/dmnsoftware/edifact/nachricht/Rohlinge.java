package de.dmnsoftware.edifact.nachricht;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import java.io.ByteArrayInputStream;

final class Rohlinge {

  static final String UTILMD = "UTILMD:D:11A:UN:S2.2";
  static final String MSCONS = "MSCONS:D:04B:UN:2.5";
  static final String APERAK = "APERAK:D:07B:UN:2.2";
  static final String CONTRL = "CONTRL:D:3:UN:2.0b";

  private Rohlinge() {}

  static Nachrichtenrohling aus(String kennung, String segmente) {
    return aus("", kennung, segmente);
  }

  static Nachrichtenrohling aus(String una, String kennung, String segmente) {
    long anzahl = segmente.chars().filter(c -> c == '\'').count() + 2;
    var text =
        una
            + "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1'"
            + "UNH+1+"
            + kennung
            + "'"
            + segmente
            + "UNT+"
            + anzahl
            + "+1'UNZ+1+REF1'";
    var leser = new InterchangeLeser(new ByteArrayInputStream(text.getBytes(ISO_8859_1)));
    return new Nachrichtensammler(leser).next();
  }
}
