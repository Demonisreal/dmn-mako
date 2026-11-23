package de.dmnsoftware.kalender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KalenderjahrTest {

  private static final Year JAHR = Year.of(2026);

  @Test
  void jahrMitDenPflichttagenIstGueltig() {
    assertThat(new Kalenderjahr(JAHR, pflichttage()).feiertage()).hasSize(5);
  }

  @Test
  void feiertageLassenSichNachDemBauNichtMehrAendern() {
    var feiertage = new ArrayList<>(pflichttage());
    var jahr = new Kalenderjahr(JAHR, feiertage);

    feiertage.add(new Feiertag(LocalDate.of(2026, 1, 6), "Heilige Drei Könige"));

    assertThat(jahr.feiertage()).hasSize(5);
    assertThatThrownBy(() -> jahr.feiertage().removeFirst())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void tagAusEinemAnderenJahrWirdAbgelehnt() {
    var feiertage = new ArrayList<>(pflichttage());
    feiertage.add(new Feiertag(LocalDate.of(2027, 1, 1), "Neujahr"));

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Kalenderjahr(JAHR, feiertage))
        .withMessage("2027-01-01 gehört nicht ins Jahr 2026");
  }

  @Test
  void doppelterTagWirdAbgelehnt() {
    var feiertage = new ArrayList<>(pflichttage());
    feiertage.add(new Feiertag(LocalDate.of(2026, 12, 24), "Sonderfeiertag"));

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Kalenderjahr(JAHR, feiertage))
        .withMessage("2026-12-24 steht doppelt im Jahr 2026");
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-01-01", "2026-12-24", "2026-12-25", "2026-12-26", "2026-12-31"})
  void ohnePflichttagWirdDasJahrAbgelehnt(LocalDate pflichttag) {
    var feiertage =
        pflichttage().stream().filter(feiertag -> !feiertag.datum().equals(pflichttag)).toList();

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Kalenderjahr(JAHR, feiertage))
        .withMessage(pflichttag + " fehlt im Jahr 2026");
  }

  private static List<Feiertag> pflichttage() {
    return List.of(
        new Feiertag(LocalDate.of(2026, 1, 1), "Neujahr"),
        new Feiertag(LocalDate.of(2026, 12, 24), "Heiligabend"),
        new Feiertag(LocalDate.of(2026, 12, 25), "1. Weihnachtstag"),
        new Feiertag(LocalDate.of(2026, 12, 26), "2. Weihnachtstag"),
        new Feiertag(LocalDate.of(2026, 12, 31), "Silvester"));
  }
}
