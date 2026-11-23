package de.dmnsoftware.edifact.syntax;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class SegmentSchreiber {

  private final OutputStream ausgabe;
  private final Trennzeichen trennzeichen;
  private final LeseGrenzen grenzen;
  private long segmentnummer;
  private long geschrieben;
  private boolean begonnen;
  private boolean defekt;

  public SegmentSchreiber(OutputStream ausgabe, Trennzeichen trennzeichen) {
    this(ausgabe, trennzeichen, LeseGrenzen.STANDARD);
  }

  public SegmentSchreiber(OutputStream ausgabe, Trennzeichen trennzeichen, LeseGrenzen grenzen) {
    this.ausgabe = ausgabe;
    this.trennzeichen = trennzeichen;
    this.grenzen = grenzen;
  }

  public Trennzeichen trennzeichen() {
    return trennzeichen;
  }

  public void schreibe(Segment segment) throws IOException {
    schreibe(List.of(segment));
  }

  public void schreibe(List<Segment> segmente) throws IOException {
    if (defekt) {
      throw new IllegalStateException("Schreiber ist nach einem Fehler nicht mehr nutzbar");
    }
    try {
      var bytes = new ByteArrayOutputStream();
      if (!begonnen && trennzeichen.unaVorhanden()) {
        bytes.writeBytes(trennzeichen.alsUna().getBytes(StandardCharsets.ISO_8859_1));
      }
      long nummer = segmentnummer;
      for (var segment : segmente) {
        bytes.writeBytes(kodiere(segment, ++nummer, geschrieben + bytes.size()));
      }
      bytes.writeTo(ausgabe);
      begonnen = true;
      segmentnummer = nummer;
      geschrieben += bytes.size();
    } catch (IOException | RuntimeException e) {
      defekt = true;
      throw e;
    }
  }

  public void flush() throws IOException {
    ausgabe.flush();
  }

  private byte[] kodiere(Segment segment, long nummer, long byteOffset) {
    var fundstelle = new Fundstelle(nummer, byteOffset);
    for (int e = 0; e < segment.elemente().size(); e++) {
      var komponenten = segment.elemente().get(e).komponenten();
      for (int k = 0; k < komponenten.size(); k++) {
        var komponente = komponenten.get(k);
        for (int i = 0; i < komponente.length(); i++) {
          char c = komponente.charAt(i);
          if (Trennzeichen.istSteuerzeichen(c) || c > 0xFF) {
            throw new EdifactSyntaxFehler(
                Grund.UNGUELTIGES_ZEICHEN,
                "U+%04X".formatted((int) c),
                new GelesenesSegment(segment, fundstelle),
                trennzeichen,
                e + 2,
                k + 1);
          }
        }
      }
    }
    var bytes = segment.alsText(trennzeichen).getBytes(StandardCharsets.ISO_8859_1);
    if (bytes.length > grenzen.segmentlaenge()) {
      throw new EdifactSyntaxFehler(
          Grund.SEGMENT_ZU_LANG,
          "höchstens " + grenzen.segmentlaenge() + " Bytes",
          new GelesenesSegment(segment, fundstelle),
          trennzeichen,
          1,
          0);
    }
    return bytes;
  }
}
