package de.dmnsoftware.edifact.interchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import org.junit.jupiter.api.Test;

class GrosseNachrichtTest {

  private static final String MESSWERT = "QTY+220:123456.789:KWH'";
  private static final int MESSWERTE = 800_000;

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
}
