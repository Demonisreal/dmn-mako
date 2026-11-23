package de.dmnsoftware.mako.klaerfall.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class KlaerfristTest {

  private final Klaerfrist frist = new Klaerfrist(Werktagsdateien.laden());

  @ParameterizedTest
  @CsvSource({
    "2026-11-23T08:15:00Z, 2026-11-24T08:15:00Z",
    "2026-11-27T14:00:00Z, 2026-11-30T14:00:00Z",
    "2026-12-23T23:30:00Z, 2026-12-27T23:30:00Z",
    "2026-10-23T10:00:00Z, 2026-10-26T11:00:00Z",
    "2035-01-02T10:00:00Z, 2035-01-03T10:00:00Z"
  })
  void einWerktagSpaeterZurGleichenOrtszeit(Instant ab, Instant faellig) {
    assertThat(frist.einWerktag(ab)).isEqualTo(faellig);
  }
}
