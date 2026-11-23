package de.dmnsoftware.kalender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WerktagsfristenTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  @ParameterizedTest(name = "nach {0} kommt {1}")
  @CsvSource({
    "2026-11-23, 2026-11-24",
    "2026-11-27, 2026-11-30",
    "2026-11-28, 2026-11-30",
    "2026-04-02, 2026-04-07",
    "2027-03-25, 2027-03-30",
    "2026-05-13, 2026-05-15",
    "2026-12-23, 2026-12-28",
    "2026-12-30, 2027-01-04",
    "2025-12-30, 2026-01-02"
  })
  void naechsterWerktag(LocalDate tag, LocalDate erwartet) {
    assertThat(KALENDER.naechsterWerktag(tag)).isEqualTo(erwartet);
    assertThat(KALENDER.plusWerktage(tag, 1)).isEqualTo(erwartet);
  }

  @ParameterizedTest(name = "{0} plus {1} Werktage ist {2}")
  @CsvSource({
    "2026-11-23, 5, 2026-11-30",
    "2026-04-01, 2, 2026-04-07",
    "2026-12-23, 3, 2026-12-30",
    "2026-12-23, 4, 2027-01-04",
    "2026-12-21, 10, 2027-01-11"
  })
  void plusWerktage(LocalDate tag, int anzahl, LocalDate erwartet) {
    assertThat(KALENDER.plusWerktage(tag, anzahl)).isEqualTo(erwartet);
  }

  @ParameterizedTest(name = "vor {0} liegt {1}")
  @CsvSource({
    "2026-11-30, 2026-11-27",
    "2026-04-07, 2026-04-02",
    "2026-04-06, 2026-04-02",
    "2027-03-30, 2027-03-25",
    "2026-12-28, 2026-12-23",
    "2027-01-04, 2026-12-30",
    "2027-01-01, 2026-12-30",
    "2026-01-02, 2025-12-30"
  })
  void letzterWerktagVor(LocalDate tag, LocalDate erwartet) {
    assertThat(KALENDER.letzterWerktagVor(tag)).isEqualTo(erwartet);
  }

  @Test
  void abfrageFuer2028IstEinFehler() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> KALENDER.istWerktag(LocalDate.of(2028, 1, 3)))
        .withMessage("Für 2028 sind keine Feiertage hinterlegt");
  }

  @Test
  void fristAus2027LaeuftNichtStillIn2028() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> KALENDER.plusWerktage(LocalDate.of(2027, 12, 20), 10))
        .withMessage("Für 2028 sind keine Feiertage hinterlegt");
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> KALENDER.naechsterWerktag(LocalDate.of(2027, 12, 30)))
        .withMessage("Für 2028 sind keine Feiertage hinterlegt");
  }

  @Test
  void nullWerktageIn2028SindEbenfallsEinFehler() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> KALENDER.plusWerktage(LocalDate.of(2028, 1, 3), 0))
        .withMessage("Für 2028 sind keine Feiertage hinterlegt");
  }

  @Test
  void ruecksprungAus2025LaeuftNichtStillIn2024() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> KALENDER.letzterWerktagVor(LocalDate.of(2025, 1, 2)))
        .withMessage("Für 2024 sind keine Feiertage hinterlegt");
  }
}
