package de.dmnsoftware.kalender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WerktagskalenderTest {

  private final Werktagskalender kalender = new Werktagskalender(List.of(nurPflichttage(2026)));

  @ParameterizedTest(name = "{0} ist in Berlin der {1}")
  @CsvSource({
    "2026-03-28T22:59:59Z, 2026-03-28",
    "2026-03-28T23:00:00Z, 2026-03-29",
    "2026-03-29T00:59:59Z, 2026-03-29",
    "2026-03-29T01:00:00Z, 2026-03-29",
    "2026-03-29T21:59:59Z, 2026-03-29",
    "2026-03-29T22:00:00Z, 2026-03-30",
    "2026-10-24T21:59:59Z, 2026-10-24",
    "2026-10-24T22:00:00Z, 2026-10-25",
    "2026-10-25T00:30:00Z, 2026-10-25",
    "2026-10-25T01:30:00Z, 2026-10-25",
    "2026-10-25T22:59:59Z, 2026-10-25",
    "2026-10-25T23:00:00Z, 2026-10-26",
    "2026-07-01T21:59:59Z, 2026-07-01",
    "2026-07-01T22:00:00Z, 2026-07-02",
    "2026-12-30T22:30:00Z, 2026-12-30",
    "2026-12-30T23:00:00Z, 2026-12-31",
    "2026-12-30T23:30:00Z, 2026-12-31",
    "2026-12-31T22:59:59Z, 2026-12-31",
    "2026-12-31T23:00:00Z, 2027-01-01"
  })
  void zeitpunktGehoertZumKalendertagInDeutscherZeit(Instant zeitpunkt, LocalDate tag) {
    assertThat(kalender.kalendertag(zeitpunkt)).isEqualTo(tag);
  }

  @Test
  void wochenendeImFehlendenJahrIstKeinStillerNichtWerktag() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> kalender.istWerktag(LocalDate.of(2027, 1, 2)))
        .satisfies(fehler -> assertThat(fehler.jahr()).isEqualTo(Year.of(2027)))
        .withMessage("Für 2027 sind keine Feiertage hinterlegt");
  }

  @Test
  void naechsterWerktagLaeuftNichtInEinFehlendesJahr() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> kalender.naechsterWerktag(LocalDate.of(2026, 12, 30)))
        .satisfies(fehler -> assertThat(fehler.jahr()).isEqualTo(Year.of(2027)));
  }

  @Test
  void letzterWerktagLaeuftNichtInEinFehlendesJahr() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> kalender.letzterWerktagVor(LocalDate.of(2026, 1, 2)))
        .satisfies(fehler -> assertThat(fehler.jahr()).isEqualTo(Year.of(2025)));
  }

  @Test
  void lueckeZwischenZweiJahrenWirdNichtUebersprungen() {
    var mitLuecke = new Werktagskalender(List.of(nurPflichttage(2026), nurPflichttage(2028)));

    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> mitLuecke.plusWerktage(LocalDate.of(2026, 12, 28), 3))
        .satisfies(fehler -> assertThat(fehler.jahr()).isEqualTo(Year.of(2027)));
  }

  @Test
  void auchNullWerktageVerlangenDasJahr() {
    assertThatExceptionOfType(KalenderjahrFehlt.class)
        .isThrownBy(() -> kalender.plusWerktage(LocalDate.of(2028, 1, 3), 0))
        .satisfies(fehler -> assertThat(fehler.jahr()).isEqualTo(Year.of(2028)));
  }

  @Test
  void doppeltesJahrWirdAbgelehnt() {
    var jahre = List.of(nurPflichttage(2026), nurPflichttage(2027), nurPflichttage(2026));

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Werktagskalender(jahre))
        .withMessage("2026 steht doppelt im Kalender");
  }

  @Test
  void nullWerktageLassenDenTagUnveraendert() {
    var samstag = LocalDate.of(2026, 11, 28);

    assertThat(kalender.plusWerktage(samstag, 0)).isEqualTo(samstag);
  }

  @Test
  void negativeAnzahlWirdAbgelehnt() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> kalender.plusWerktage(LocalDate.of(2026, 11, 23), -1))
        .withMessage("Werktage werden nur vorwärts gezählt, nicht -1");
  }

  private static Kalenderjahr nurPflichttage(int jahr) {
    return new Kalenderjahr(
        Year.of(jahr),
        Stream.of("01-01", "12-24", "12-25", "12-26", "12-31")
            .map(tag -> new Feiertag(LocalDate.parse(jahr + "-" + tag), "Pflichttag"))
            .toList());
  }
}
