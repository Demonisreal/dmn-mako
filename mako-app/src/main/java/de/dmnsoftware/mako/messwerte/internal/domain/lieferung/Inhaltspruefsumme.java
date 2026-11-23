package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class Inhaltspruefsumme {

  private static final Nachrichtenschreiber SCHREIBER =
      new Nachrichtenschreiber(Trennzeichen.STANDARD);

  private Inhaltspruefsumme() {}

  public static String von(Mscons mscons) {
    var text = new StringBuilder();
    for (var segment : SCHREIBER.schreiben(mscons)) {
      text.append(segment.alsText(Trennzeichen.STANDARD));
    }
    return HexFormat.of()
        .formatHex(sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)));
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
