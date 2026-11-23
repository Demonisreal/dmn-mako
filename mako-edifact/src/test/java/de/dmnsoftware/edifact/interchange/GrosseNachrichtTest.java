package de.dmnsoftware.edifact.interchange;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GrosseNachrichtTest {

  private static final String MESSWERT = "QTY+220:123456.789:KWH'";
  private static final int MESSWERTE = 800_000;
  private static final String UNH = "UNH+1+MSCONS:D:04B:UN:2.5'";
  private static final String FTX = "FTX+ACB+++";
  private static final int FUELLSEGMENT = 4096;

  @Test
  void achtzehnMegabyteLaufenImStromDurch() {
    long nutzsegmente = 0;
    long bytes;
    try (var leser = new InterchangeLeser(new Interchangeerzeuger(1, MESSWERTE, MESSWERT))) {
      while (leser.hasNext()) {
        if (leser.next() instanceof Ereignis.Nutzsegment) {
          nutzsegmente++;
        }
      }
      bytes = leser.stand().byteOffset();
    }

    assertThat(nutzsegmente).isEqualTo(MESSWERTE);
    assertThat(bytes).isGreaterThan(18_000_000);
  }

  @Test
  void imSammlerEndetDieselbeNachrichtAnDerGrenze() {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> {
              try (var leser =
                  new InterchangeLeser(new Interchangeerzeuger(1, MESSWERTE, MESSWERT))) {
                new Nachrichtensammler(leser).forEachRemaining(rohling -> {});
              }
            });

    assertThat(fehler.grund()).isEqualTo(Grund.NACHRICHT_ZU_GROSS);
    assertThat(fehler.fundstelle().byteOffset())
        .isLessThanOrEqualTo(Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT + 200);
  }

  @Test
  void genauVierMebibyteWerdenGesammelt() {
    var rohlinge = sammeln(nachrichtMit(Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT));

    assertThat(rohlinge)
        .singleElement()
        .satisfies(rohling -> assertThat(rohling.segmente()).isNotEmpty());
  }

  @Test
  void einByteUeberVierMebibyteIstZuGross() {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> sammeln(nachrichtMit(Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT + 1)));

    assertThat(fehler.grund()).isEqualTo(Grund.NACHRICHT_ZU_GROSS);
  }

  private static List<Nachrichtenrohling> sammeln(byte[] interchange) {
    List<Nachrichtenrohling> rohlinge = new ArrayList<>();
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(interchange))) {
      new Nachrichtensammler(leser).forEachRemaining(rohlinge::add);
    }
    return rohlinge;
  }

  private static byte[] nachrichtMit(long bytesBisZumUnt) {
    long rest = bytesBisZumUnt - UNH.length();
    long volle = rest / FUELLSEGMENT;
    int letztes = (int) (rest % FUELLSEGMENT);
    if (letztes > 0 && letztes < FTX.length() + 2) {
      volle--;
      letztes += FUELLSEGMENT;
    }
    var text =
        new StringBuilder("UNB+UNOC:3+9930000000034:500+9910000000010:500+261123:0815+GRENZE++TL'")
            .append(UNH);
    for (long i = 0; i < volle; i++) {
      text.append(fuellsegment(FUELLSEGMENT));
    }
    if (letztes > 0) {
      text.append(fuellsegment(letztes));
    }
    long segmente = volle + (letztes > 0 ? 1 : 0) + 2;
    text.append("UNT+").append(segmente).append("+1'UNZ+1+GRENZE'");
    return text.toString().getBytes(ISO_8859_1);
  }

  private static String fuellsegment(int laenge) {
    return FTX + "x".repeat(laenge - FTX.length() - 1) + "'";
  }
}
