package de.dmnsoftware.edifact.interchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("speicher")
class SpeicherTest {

  private static final int NACHRICHTEN = 10;
  private static final int NUTZSEGMENTE = 99_998;

  @Test
  void millionSegmenteMitZweiunddreissigMegabyteHeap() {
    assertThat(Runtime.getRuntime().maxMemory()).isLessThanOrEqualTo(32L * 1024 * 1024);
    long nutzsegmente = 0;
    int nachrichten = 0;
    long segmente = 0;

    try (var leser =
        new InterchangeLeser(
            new Interchangeerzeuger(NACHRICHTEN, NUTZSEGMENTE, "QTY+220:1.25:KWH'"))) {
      segmente++;
      while (leser.hasNext()) {
        segmente++;
        switch (leser.next()) {
          case Ereignis.Nutzsegment _ -> nutzsegmente++;
          case Ereignis.NachrichtEnde _ -> nachrichten++;
          case Ereignis.NachrichtBeginn _, Ereignis.InterchangeEnde _ -> {}
        }
      }
    }

    assertThat(segmente).isGreaterThanOrEqualTo(1_000_000);
    assertThat(nachrichten).isEqualTo(NACHRICHTEN);
    assertThat(nutzsegmente).isEqualTo((long) NACHRICHTEN * NUTZSEGMENTE);
  }

  @Test
  void sammlerBrichtVorDemSpeicherAb() {
    assertThat(Runtime.getRuntime().maxMemory()).isLessThanOrEqualTo(32L * 1024 * 1024);
    var vieleLeereElemente = "ABC" + "+:".repeat(40) + "'";

    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () -> {
              try (var leser =
                  new InterchangeLeser(
                      new Interchangeerzeuger(1, 10_000_000, vieleLeereElemente))) {
                new Nachrichtensammler(leser, 256 * 1024).forEachRemaining(rohling -> {});
              }
            });

    assertThat(fehler.grund()).isEqualTo(Grund.NACHRICHT_ZU_GROSS);
    assertThat(fehler.segmentposition()).isGreaterThan(3_000);
  }
}
