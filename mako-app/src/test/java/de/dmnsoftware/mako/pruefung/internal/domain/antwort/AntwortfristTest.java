package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import java.time.Instant;
import java.time.LocalTime;
import java.time.MonthDay;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AntwortfristTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();
  private static final List<Toleranzfenster> TOLERANZ =
      List.of(
          new Toleranzfenster(
              MonthDay.of(3, 31), LocalTime.of(18, 0), MonthDay.of(4, 2), LocalTime.MIDNIGHT),
          new Toleranzfenster(
              MonthDay.of(9, 30), LocalTime.of(18, 0), MonthDay.of(10, 2), LocalTime.MIDNIGHT));

  @ParameterizedTest
  @CsvSource({
    "CONTRL, UTILMD, 2026-10-07T10:00:00Z, 2026-10-07T10:15:00Z",
    "CONTRL, UTILMD, 2026-10-10T10:00:00Z, 2026-10-10T16:00:00Z",
    "CONTRL, UTILMD, 2026-10-11T10:00:00Z, 2026-10-11T10:15:00Z",
    "CONTRL, MSCONS, 2026-10-07T10:00:00Z, 2026-10-07T16:00:00Z",
    "APERAK, UTILMD, 2026-10-07T10:00:00Z, 2026-10-07T10:45:00Z",
    "APERAK, UTILMD, 2026-10-10T21:30:00Z, 2026-10-11T10:00:00Z",
    "APERAK, UTILMD, 2026-10-09T22:30:00Z, 2026-10-11T10:00:00Z",
    "APERAK, MSCONS, 2026-10-07T10:00:00Z, 2026-10-08T10:00:00Z",
    "APERAK, MSCONS, 2026-10-02T10:00:00Z, 2026-10-05T10:00:00Z",
    "APERAK, MSCONS, 2026-12-24T09:00:00Z, 2026-12-28T11:00:00Z",
    "CONTRL, '', 2026-10-07T10:00:00Z, 2026-10-07T10:15:00Z",
    "APERAK, '', 2026-10-07T10:00:00Z, 2026-10-07T10:45:00Z",
  })
  void fristNachArtTypUndWochentag(Antwortart art, String typ, Instant eingang, Instant faellig) {
    var nachrichtentyp = Optional.of(typ).filter(text -> !text.isEmpty());
    assertThat(Antwortfrist.fuer(art, nachrichtentyp, eingang, KALENDER, TOLERANZ).faelligBis())
        .isEqualTo(faellig);
  }

  @ParameterizedTest
  @CsvSource({
    "2026-09-30T15:59:00Z, false",
    "2026-09-30T16:00:00Z, true",
    "2026-10-01T21:59:00Z, true",
    "2026-10-01T22:00:00Z, false",
    "2027-03-31T16:00:00Z, true",
    "2027-04-01T22:00:00Z, false",
  })
  void toleranzUmDieFormatumstellung(Instant eingang, boolean toleranz) {
    assertThat(
            Antwortfrist.fuer(Antwortart.APERAK, Optional.of("UTILMD"), eingang, KALENDER, TOLERANZ)
                .toleranz())
        .isEqualTo(toleranz);
  }
}
