package de.dmnsoftware.edifact.syntax;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

public final class SegmentLeser implements Iterator<GelesenesSegment>, AutoCloseable {

  private static final int UNA_LAENGE = 9;

  private final InputStream eingabe;
  private final LeseGrenzen grenzen;
  private final byte[] puffer = new byte[8192];
  private final StringBuilder roh = new StringBuilder();
  private final List<Datenelement> elemente = new ArrayList<>();
  private final List<String> komponenten = new ArrayList<>();
  private final StringBuilder text = new StringBuilder();
  private int gefuellt;
  private int position;
  private long offset;
  private long segmentnummer;
  private long segmentbeginn;
  private Trennzeichen trennzeichen;
  private GelesenesSegment vorgelesen;
  private boolean dateiende;
  private boolean defekt;

  public SegmentLeser(InputStream eingabe) {
    this(eingabe, LeseGrenzen.STANDARD);
  }

  public SegmentLeser(InputStream eingabe, LeseGrenzen grenzen) {
    this.eingabe = eingabe;
    this.grenzen = grenzen;
  }

  public Trennzeichen trennzeichen() {
    if (trennzeichen == null) {
      pruefeNutzbar();
      try {
        trennzeichen = liesUna();
      } catch (RuntimeException e) {
        defekt = true;
        throw e;
      }
    }
    return trennzeichen;
  }

  public Fundstelle stand() {
    return new Fundstelle(segmentnummer, offset);
  }

  @Override
  public boolean hasNext() {
    pruefeNutzbar();
    if (vorgelesen == null && !dateiende) {
      try {
        vorgelesen = liesSegment();
      } catch (RuntimeException e) {
        defekt = true;
        throw e;
      }
    }
    return vorgelesen != null;
  }

  @Override
  public GelesenesSegment next() {
    if (!hasNext()) {
      throw new NoSuchElementException();
    }
    var segment = vorgelesen;
    vorgelesen = null;
    return segment;
  }

  @Override
  public void close() {
    try {
      eingabe.close();
    } catch (IOException e) {
      throw new EdifactLesefehler("Schließen fehlgeschlagen", offset, e);
    }
  }

  private void pruefeNutzbar() {
    if (defekt) {
      throw new IllegalStateException("Leser ist nach einem Fehler nicht mehr nutzbar");
    }
  }

  private Trennzeichen liesUna() {
    fuelleAnfang();
    if (gefuellt < 3 || puffer[0] != 'U' || puffer[1] != 'N' || puffer[2] != 'A') {
      return Trennzeichen.STANDARD;
    }
    var una = new String(puffer, 0, Math.min(gefuellt, UNA_LAENGE), StandardCharsets.ISO_8859_1);
    if (gefuellt < UNA_LAENGE) {
      throw new EdifactSyntaxFehler(
          Grund.UNERWARTETES_ENDE,
          "UNA unvollständig",
          new Fundstelle(0, gefuellt),
          "",
          "",
          0,
          0,
          una);
    }
    Trennzeichen gelesen;
    try {
      gelesen = Trennzeichen.ausUna(una.substring(3));
    } catch (IllegalArgumentException e) {
      throw new EdifactSyntaxFehler(
          Grund.UNA_UNGUELTIG, e.getMessage(), new Fundstelle(0, 0), "", "", 0, 0, una);
    }
    position = UNA_LAENGE;
    offset = UNA_LAENGE;
    pruefeGesamtgroesse();
    ueberspringeZeilenumbrueche();
    return gelesen;
  }

  private GelesenesSegment liesSegment() {
    var trenner = trennzeichen();
    if (schaue() < 0) {
      dateiende = true;
      return null;
    }
    pruefeUnterbrechung();
    segmentnummer++;
    segmentbeginn = offset;
    roh.setLength(0);
    elemente.clear();
    komponenten.clear();
    text.setLength(0);
    while (true) {
      char z = naechstesZeichen();
      if (z == trenner.freigabe()) {
        text.append(freigegebenesZeichen(trenner));
      } else if (z == trenner.komponente()) {
        komponenteBeenden();
      } else if (z == trenner.datenelement()) {
        elementBeenden();
        if (elemente.size() > grenzen.elementeJeSegment()) {
          throw fehler(
              Grund.ZU_VIELE_ELEMENTE,
              "höchstens " + grenzen.elementeJeSegment(),
              offset - 1,
              0,
              0);
        }
      } else if (z == trenner.segmentende()) {
        elementBeenden();
        break;
      } else if (Trennzeichen.istSteuerzeichen(z)) {
        throw fehlerHier(Grund.UNGUELTIGES_ZEICHEN, "0x%02X".formatted((int) z), offset - 1);
      } else {
        text.append(z);
      }
    }
    ueberspringeZeilenumbrueche();
    return new GelesenesSegment(segment(), new Fundstelle(segmentnummer, segmentbeginn));
  }

  private char naechstesZeichen() {
    int b = lies();
    if (b < 0) {
      throw fehlerHier(Grund.UNERWARTETES_ENDE, "Segmentende fehlt", offset);
    }
    return (char) b;
  }

  private char freigegebenesZeichen(Trennzeichen trenner) {
    long freigabe = offset - 1;
    int b = lies();
    if (b < 0 || !trenner.mussFreigegeben((char) b)) {
      throw fehlerHier(Grund.FREIGABE_UNGUELTIG, b < 0 ? "am Dateiende" : "", freigabe);
    }
    return (char) b;
  }

  private void komponenteBeenden() {
    komponenten.add(text.toString());
    text.setLength(0);
    if (komponenten.size() >= grenzen.komponentenJeElement()) {
      throw fehlerHier(
          Grund.ZU_VIELE_KOMPONENTEN, "höchstens " + grenzen.komponentenJeElement(), offset - 1);
    }
  }

  private void elementBeenden() {
    komponenten.add(text.toString());
    text.setLength(0);
    elemente.add(new Datenelement(komponenten));
    komponenten.clear();
  }

  private Segment segment() {
    var kennung = elemente.getFirst();
    var tag = kennung.komponente(0);
    if (kennung.komponenten().size() != 1 || !Segment.gueltigeKennung(tag)) {
      throw fehler(Grund.SEGMENTKENNUNG_UNGUELTIG, "", segmentbeginn, 1, 1);
    }
    if (tag.equals("UNA")) {
      throw fehler(Grund.UNERWARTETES_SEGMENT, "UNA nur am Dateianfang", segmentbeginn, 1, 1);
    }
    return new Segment(tag, elemente.subList(1, elemente.size()));
  }

  private int lies() {
    if (position == gefuellt && !nachfuellen()) {
      return -1;
    }
    int b = puffer[position++] & 0xFF;
    offset++;
    pruefeGesamtgroesse();
    roh.append((char) b);
    if (roh.length() > grenzen.segmentlaenge()) {
      throw fehlerHier(
          Grund.SEGMENT_ZU_LANG, "höchstens " + grenzen.segmentlaenge() + " Bytes", offset - 1);
    }
    return b;
  }

  private int schaue() {
    if (position == gefuellt && !nachfuellen()) {
      return -1;
    }
    return puffer[position] & 0xFF;
  }

  private void ueberspringeZeilenumbrueche() {
    for (int b = schaue(); b == '\r' || b == '\n'; b = schaue()) {
      position++;
      offset++;
      pruefeGesamtgroesse();
    }
  }

  private void pruefeGesamtgroesse() {
    if (offset > grenzen.gesamtbytes()) {
      throw fehlerHier(
          Grund.DATEI_ZU_GROSS, "höchstens " + grenzen.gesamtbytes() + " Bytes", offset - 1);
    }
  }

  private void pruefeUnterbrechung() {
    if (Thread.currentThread().isInterrupted()) {
      throw new EdifactLesefehler("Lesen abgebrochen", offset, new InterruptedIOException());
    }
  }

  private void fuelleAnfang() {
    try {
      int n;
      while (gefuellt < UNA_LAENGE
          && (n = eingabe.read(puffer, gefuellt, puffer.length - gefuellt)) >= 0) {
        gefuellt += n;
      }
    } catch (IOException e) {
      throw new EdifactLesefehler("Lesen fehlgeschlagen", offset, e);
    }
  }

  private boolean nachfuellen() {
    pruefeUnterbrechung();
    try {
      int n = eingabe.read(puffer, 0, puffer.length);
      if (n <= 0) {
        return false;
      }
      gefuellt = n;
      position = 0;
      return true;
    } catch (IOException e) {
      throw new EdifactLesefehler("Lesen fehlgeschlagen", offset, e);
    }
  }

  private EdifactSyntaxFehler fehlerHier(Grund grund, String detail, long byteOffset) {
    return fehler(grund, detail, byteOffset, elemente.size() + 1, komponenten.size() + 1);
  }

  private EdifactSyntaxFehler fehler(
      Grund grund, String detail, long byteOffset, int elementposition, int komponentenposition) {
    var tag = elemente.isEmpty() ? "" : elemente.getFirst().komponente(0);
    return new EdifactSyntaxFehler(
        grund,
        detail,
        new Fundstelle(segmentnummer, byteOffset),
        Segment.gueltigeKennung(tag) ? tag : "",
        elemente.size() > 1 ? elemente.get(1).komponente(0) : "",
        elementposition,
        komponentenposition,
        roh);
  }
}
