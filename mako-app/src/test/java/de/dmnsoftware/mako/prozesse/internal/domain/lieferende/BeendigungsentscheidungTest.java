package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Widerspruch;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Zustimmung;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BeendigungsentscheidungTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  private static final LocalDate UET = LocalDate.of(2026, 11, 23);

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  @ParameterizedTest(name = "Eingang {0} ergibt {1}")
  @CsvSource({
    "2026-11-23T16:00:00Z, A36",
    "2026-11-24T05:59:00Z, A36",
    "2026-11-24T06:00:00Z, A36",
    "2026-11-24T06:00:01Z, A43",
    "2026-11-24T06:01:00Z, A43",
    "2026-11-25T06:00:00Z, A43"
  })
  void anfrageNach7UhrDesErstenWerktagsIstVerspaetet(Instant eingang, String code) {
    assertThat(entscheidung(eingang, UET, Optional.empty()).code()).isEqualTo(code);
  }

  @ParameterizedTest(name = "Eingang {0} im Sommer ergibt {1}")
  @CsvSource({
    "2026-07-14T04:59:00Z, A36",
    "2026-07-14T05:00:00Z, A36",
    "2026-07-14T05:01:00Z, A43"
  })
  void siebenUhrGiltInSommerzeit(Instant eingang, String code) {
    assertThat(entscheidung(eingang, LocalDate.of(2026, 7, 13), Optional.empty()).code())
        .isEqualTo(code);
  }

  @ParameterizedTest(name = "Vertragsbindung bis {0} ergibt {1}")
  @CsvSource({"2026-11-24, A36", "2026-11-25, A35", "2027-03-31, A35"})
  void vertragsbindungAbDemAngefragtenBeginnWiderspricht(LocalDate bis, String code) {
    assertThat(entscheidung(Instant.parse("2026-11-23T16:00:00Z"), UET, Optional.of(bis)).code())
        .isEqualTo(code);
  }

  @Test
  void zustimmungEndetZumAngefragtenBeginn() {
    assertThat(entscheidung(Instant.parse("2026-11-23T16:00:00Z"), UET, Optional.empty()))
        .isEqualTo(new Zustimmung("A36", BEGINN));
  }

  @Test
  void verspaetungGehtVorVertragsbindung() {
    assertThat(
            entscheidung(
                Instant.parse("2026-11-24T07:00:00Z"), UET, Optional.of(LocalDate.of(2027, 3, 31))))
        .isEqualTo(new Widerspruch("A43"));
  }

  @Test
  void ohneKalenderjahrGiltDieAnfrageAlsRechtzeitig() {
    assertThat(
            entscheidung(
                Instant.parse("2027-12-31T10:00:00Z"),
                LocalDate.of(2027, 12, 30),
                Optional.empty()))
        .isEqualTo(new Zustimmung("A36", BEGINN));
  }

  private static Beendigungsentscheidung entscheidung(
      Instant eingang, LocalDate uet, Optional<LocalDate> vertragsbindungBis) {
    return Beendigungsentscheidung.treffen(
        new Beendigungsanfrage(eingang, uet, BEGINN, vertragsbindungBis, Messtechnik.IMS), RECHNER);
  }
}
