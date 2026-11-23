package de.dmnsoftware.edifact.interchange;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.InputStream;

final class Interchangeerzeuger extends InputStream {

  private final int nachrichten;
  private final int jeNachricht;
  private final String nutzsegment;
  private long schritt;
  private byte[] stueck = new byte[0];
  private int position;

  Interchangeerzeuger(int nachrichten, int nutzsegmente, String nutzsegment) {
    this.nachrichten = nachrichten;
    this.jeNachricht = nutzsegmente + 2;
    this.nutzsegment = nutzsegment;
  }

  @Override
  public int read() {
    return nachfuellen() ? stueck[position++] & 0xFF : -1;
  }

  @Override
  public int read(byte[] ziel, int versatz, int laenge) {
    if (laenge == 0) {
      return 0;
    }
    if (!nachfuellen()) {
      return -1;
    }
    int anzahl = Math.min(laenge, stueck.length - position);
    System.arraycopy(stueck, position, ziel, versatz, anzahl);
    position += anzahl;
    return anzahl;
  }

  private boolean nachfuellen() {
    while (position == stueck.length) {
      var segment = segment(schritt++);
      if (segment == null) {
        return false;
      }
      stueck = segment.getBytes(ISO_8859_1);
      position = 0;
    }
    return true;
  }

  private String segment(long schritt) {
    if (schritt == 0) {
      return "UNB+UNOC:3+9930000000034:500+9910000000010:500+261123:0815+SPEICHER++TL'";
    }
    long index = schritt - 1;
    long nachricht = index / jeNachricht;
    long stelle = index % jeNachricht;
    if (nachricht < nachrichten) {
      if (stelle == 0) {
        return "UNH+" + nachricht + "+MSCONS:D:04B:UN:2.5'";
      }
      if (stelle == jeNachricht - 1) {
        return "UNT+" + jeNachricht + "+" + nachricht + "'";
      }
      return nutzsegment;
    }
    return nachricht == nachrichten && stelle == 0 ? "UNZ+" + nachrichten + "+SPEICHER'" : null;
  }
}
