package de.dmnsoftware.kalender;

import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class FeiertagslistenTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  @Test
  void jahr2025EntsprichtDenGrauenWochentagenDesBdewKalenders() {
    assertThat(freieWochentage(2025))
        .containsExactlyElementsOf(
            tage(
                "2025-01-01",
                "2025-01-06",
                "2025-04-18",
                "2025-04-21",
                "2025-05-01",
                "2025-05-08",
                "2025-05-29",
                "2025-06-06",
                "2025-06-09",
                "2025-06-19",
                "2025-08-15",
                "2025-10-03",
                "2025-10-31",
                "2025-11-19",
                "2025-12-24",
                "2025-12-25",
                "2025-12-26",
                "2025-12-31"));
  }

  @Test
  void jahr2026EntsprichtDerRecherche() {
    assertThat(freieWochentage(2026))
        .containsExactlyElementsOf(
            tage(
                "2026-01-01",
                "2026-01-06",
                "2026-04-03",
                "2026-04-06",
                "2026-05-01",
                "2026-05-14",
                "2026-05-25",
                "2026-06-04",
                "2026-11-18",
                "2026-12-24",
                "2026-12-25",
                "2026-12-31"));
  }

  @Test
  void jahr2027EntsprichtDerRecherche() {
    assertThat(freieWochentage(2027))
        .containsExactlyElementsOf(
            tage(
                "2027-01-01",
                "2027-01-06",
                "2027-03-08",
                "2027-03-26",
                "2027-03-29",
                "2027-05-06",
                "2027-05-17",
                "2027-05-27",
                "2027-09-20",
                "2027-11-01",
                "2027-11-17",
                "2027-12-24",
                "2027-12-31"));
  }

  @ParameterizedTest
  @ValueSource(ints = {2025, 2026, 2027})
  void wochenendenSindNieWerktage(int jahr) {
    var anfang = LocalDate.of(jahr, 1, 1);

    assertThat(anfang.datesUntil(anfang.plusYears(1)).filter(this::istWochenende))
        .hasSize(104)
        .noneMatch(KALENDER::istWerktag);
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource({
    "2027-03-08, Internationaler Frauentag nur in Berlin und Mecklenburg-Vorpommern",
    "2027-09-20, Weltkindertag nur in Thüringen",
    "2027-11-01, Allerheiligen nur in fünf Ländern",
    "2025-11-19, Buß- und Bettag nur in Sachsen",
    "2026-11-18, Buß- und Bettag nur in Sachsen",
    "2027-11-17, Buß- und Bettag nur in Sachsen",
    "2026-01-06, Heilige Drei Könige nur in drei Ländern",
    "2027-01-06, Heilige Drei Könige nur in drei Ländern",
    "2026-06-04, Fronleichnam nicht in allen Ländern",
    "2027-05-27, Fronleichnam nicht in allen Ländern"
  })
  void feiertagInEinemLandGiltBundesweit(LocalDate tag, String grund) {
    assertThat(KALENDER.istWerktag(tag)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "2025-12-24",
        "2025-12-31",
        "2026-12-24",
        "2026-12-31",
        "2027-12-24",
        "2027-12-31"
      })
  void heiligabendUndSilvesterSindKeineWerktage(LocalDate tag) {
    assertThat(KALENDER.istWerktag(tag)).isFalse();
  }

  @Test
  void augsburgerFriedensfestIstNurKommunalUndBleibtWerktag() {
    assertThat(KALENDER.istWerktag(LocalDate.of(2025, 8, 8))).isTrue();
  }

  @Test
  void sondertageAus2025WiederholenSichNicht() {
    assertThat(KALENDER.istWerktag(LocalDate.of(2026, 5, 8))).isTrue();
  }

  private List<LocalDate> freieWochentage(int jahr) {
    var anfang = LocalDate.of(jahr, 1, 1);
    return anfang
        .datesUntil(anfang.plusYears(1))
        .filter(tag -> !istWochenende(tag))
        .filter(tag -> !KALENDER.istWerktag(tag))
        .toList();
  }

  private boolean istWochenende(LocalDate tag) {
    return tag.getDayOfWeek() == SATURDAY || tag.getDayOfWeek() == SUNDAY;
  }

  private static List<LocalDate> tage(String... daten) {
    return Stream.of(daten).map(LocalDate::parse).toList();
  }
}
