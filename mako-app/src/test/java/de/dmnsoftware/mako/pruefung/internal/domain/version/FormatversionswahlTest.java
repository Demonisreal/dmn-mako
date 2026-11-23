package de.dmnsoftware.mako.pruefung.internal.domain.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortregeln;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.ErcZuordnung;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FormatversionswahlTest {

  private static final Nachrichtenkennung TEST =
      new Nachrichtenkennung("UTILMD", "D", "11A", "UN", "S9.9");

  private static final Formatversion OKTOBER_2026 =
      version("2026-10-01", Nachrichtenkennung.UTILMD);
  private static final Formatversion OKTOBER_2027 =
      version("2027-10-01", Nachrichtenkennung.UTILMD);
  private static final Formatversion TESTVERSION = version("2099-04-01", TEST);

  private final Formatversionswahl wahl =
      new Formatversionswahl(new Regelwerk(List.of(TESTVERSION, OKTOBER_2027, OKTOBER_2026)));

  @ParameterizedTest
  @CsvSource({
    "2026-09-30T21:59:00Z, ",
    "2026-09-30T22:00:00Z, 2026-10-01",
    "2027-09-30T21:59:00Z, 2026-10-01",
    "2027-09-30T22:00:00Z, 2027-10-01",
    "2099-03-31T21:59:00Z, 2027-10-01",
    "2099-03-31T22:00:00Z, ",
  })
  void stichtagNachDeutscherZeitBeiGleicherKennung(Instant bezug, LocalDate erwartet) {
    assertThat(wahl.waehle(Nachrichtenkennung.UTILMD, bezug).map(Formatversion::gueltigAb))
        .isEqualTo(Optional.ofNullable(erwartet));
  }

  @Test
  void kennungEntscheidetZwischenParallelenStaenden() {
    assertThat(wahl.waehle(TEST, Instant.parse("2099-05-01T10:00:00Z"))).contains(TESTVERSION);
    assertThat(wahl.waehle(TEST, Instant.parse("2027-05-01T10:00:00Z"))).isEmpty();
    assertThat(wahl.waehle(Nachrichtenkennung.MSCONS, Instant.parse("2027-05-01T10:00:00Z")))
        .isEmpty();
  }

  @Test
  void zweiStaendeAmSelbenTagSindVerboten() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Regelwerk(List.of(OKTOBER_2026, version("2026-10-01", TEST))))
        .withMessage("Zwei Formatversionen gelten ab 2026-10-01");
  }

  private static Formatversion version(String gueltigAb, Nachrichtenkennung kennung) {
    return new Formatversion(
        LocalDate.parse(gueltigAb),
        new Regelstand(gueltigAb, "0".repeat(64)),
        Map.of(kennung.typ(), kennung),
        Map.of(),
        new Pruefidentifikatoren(List.of()),
        new Antwortregeln(new ErcZuordnung(Map.of()), List.of()));
  }
}
