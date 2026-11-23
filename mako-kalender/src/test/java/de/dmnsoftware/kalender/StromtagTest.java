package de.dmnsoftware.kalender;

import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;

class StromtagTest {

  private static final LocalDate ERSTER = LocalDate.of(2000, 1, 1);
  private static final LocalDate LETZTER = LocalDate.of(2032, 12, 31);

  @ParameterizedTest(name = "{0} hat {4} Viertelstunden ({5})")
  @CsvFileSource(resources = "/zeitumstellung-strom.csv", delimiter = ';', numLinesToSkip = 1)
  void umstellungstageEntsprechenDerTabelleImAhb(
      LocalDate von,
      LocalDate bis,
      Instant beginn,
      Instant ende,
      int viertelstunden,
      String quelle,
      String anmerkung) {
    var tag = new Stromtag(von);

    assertThat(tag.datum().plusDays(1)).isEqualTo(bis);
    assertThat(tag.beginn()).isEqualTo(beginn);
    assertThat(tag.ende()).isEqualTo(ende);
    assertThat(tag.viertelstunden()).isEqualTo(viertelstunden);
  }

  @Test
  void alleAnderenTageDerTabellenjahreHaben96Viertelstunden() throws IOException {
    var umstellungstage = umstellungstage();

    assertThat(ERSTER.datesUntil(LETZTER.plusDays(1)))
        .filteredOn(tag -> !umstellungstage.contains(tag))
        .allSatisfy(tag -> assertThat(new Stromtag(tag).viertelstunden()).isEqualTo(96));
  }

  @Test
  void tabelleHatJeJahrGenauEinenKurzenUndEinenLangenTag() throws IOException {
    var zeilen = zeilen();

    for (int jahr = ERSTER.getYear(); jahr <= LETZTER.getYear(); jahr++) {
      var praefix = jahr + "-";
      assertThat(zeilen)
          .as("Jahr %d", jahr)
          .filteredOn(zeile -> zeile.startsWith(praefix))
          .extracting(zeile -> zeile.split(";", -1)[4])
          .containsExactly("92", "100");
    }
  }

  @Test
  void tageswechselImWinterLiegtUm23UhrUtc() {
    var tag = new Stromtag(LocalDate.of(2026, 1, 15));

    assertThat(tag.beginn()).isEqualTo(Instant.parse("2026-01-14T23:00:00Z"));
    assertThat(tag.ende()).isEqualTo(Instant.parse("2026-01-15T23:00:00Z"));
  }

  @Test
  void tageswechselImSommerLiegtUm22UhrUtc() {
    var tag = new Stromtag(LocalDate.of(2026, 7, 15));

    assertThat(tag.beginn()).isEqualTo(Instant.parse("2026-07-14T22:00:00Z"));
    assertThat(tag.ende()).isEqualTo(Instant.parse("2026-07-15T22:00:00Z"));
  }

  @ParameterizedTest(name = "{0} gehört zum {1}")
  @CsvSource({
    "2026-10-24T22:00:00Z, 2026-10-25",
    "2026-10-25T00:59:59Z, 2026-10-25",
    "2026-10-25T01:00:00Z, 2026-10-25",
    "2026-10-25T22:59:59.999Z, 2026-10-25",
    "2026-10-25T23:00:00Z, 2026-10-26",
    "2026-03-28T22:59:59Z, 2026-03-28",
    "2026-03-28T23:00:00Z, 2026-03-29",
    "2026-03-29T21:59:59Z, 2026-03-29",
    "2026-03-29T22:00:00Z, 2026-03-30",
    "2026-12-31T23:00:00Z, 2027-01-01"
  })
  void zeitpunktGehoertZumBerlinerKalendertag(Instant zeitpunkt, LocalDate datum) {
    assertThat(Stromtag.von(zeitpunkt)).isEqualTo(new Stromtag(datum));
  }

  private static Set<LocalDate> umstellungstage() throws IOException {
    return zeilen().stream()
        .map(zeile -> LocalDate.parse(zeile.substring(0, zeile.indexOf(';'))))
        .collect(toUnmodifiableSet());
  }

  private static List<String> zeilen() throws IOException {
    try (InputStream tabelle =
        StromtagTest.class.getResourceAsStream("/zeitumstellung-strom.csv")) {
      return new String(tabelle.readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).toList();
    }
  }
}
