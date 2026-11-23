package de.dmnsoftware.mako.prozesse.internal.domain.frist;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FristenrechnerTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  @ParameterizedTest(name = "ÜZ {0} ergibt {1}")
  @CsvSource({
    "2026-11-23T09:00:00Z, 2026-11-24T10:00:00Z",
    "2026-11-27T09:00:00Z, 2026-11-30T10:00:00Z",
    "2026-11-28T09:00:00Z, 2026-11-30T10:00:00Z",
    "2026-12-23T09:00:00Z, 2026-12-28T10:00:00Z",
    "2026-12-30T09:00:00Z, 2027-01-04T10:00:00Z",
    "2026-12-30T22:30:00Z, 2027-01-04T10:00:00Z",
    "2026-12-30T23:00:00Z, 2027-01-04T10:00:00Z",
    "2026-10-24T22:30:00Z, 2026-10-26T10:00:00Z",
    "2026-10-25T23:30:00Z, 2026-10-27T10:00:00Z",
    "2026-03-27T09:00:00Z, 2026-03-30T09:00:00Z",
    "2026-03-28T23:30:00Z, 2026-03-30T09:00:00Z",
    "2026-07-12T22:30:00Z, 2026-07-14T09:00:00Z"
  })
  void antwortDesNetzbetreibersUm11UhrAmErstenWerktag(Instant uez, Instant faellig) {
    assertThat(RECHNER.antwortNetzbetreiber(uez))
        .isEqualTo(new Faellig(faellig, Optional.of(faellig.minusSeconds(3600))));
  }

  @ParameterizedTest(name = "ÜT {0}: Anfrage bis {1}, Antwort bis {2}, Beendigung bis {3}")
  @CsvSource({
    "2026-11-23, 2026-11-24T06:00:00Z, 2026-11-24T08:00:00Z, 2026-11-24T11:00:00Z",
    "2026-11-27, 2026-11-30T06:00:00Z, 2026-11-30T08:00:00Z, 2026-11-30T11:00:00Z",
    "2026-12-23, 2026-12-28T06:00:00Z, 2026-12-28T08:00:00Z, 2026-12-28T11:00:00Z",
    "2026-07-10, 2026-07-13T05:00:00Z, 2026-07-13T07:00:00Z, 2026-07-13T10:00:00Z",
    "2026-10-23, 2026-10-26T06:00:00Z, 2026-10-26T08:00:00Z, 2026-10-26T11:00:00Z",
    "2027-12-29, 2027-12-30T06:00:00Z, 2027-12-30T08:00:00Z, 2027-12-30T11:00:00Z"
  })
  void stichzeitenDesLieferendes(
      LocalDate uet, Instant anfrage, Instant antwort, Instant beendigung) {
    assertThat(RECHNER.anfrageBeendigung(uet)).isEqualTo(new Faellig(anfrage, Optional.empty()));
    assertThat(RECHNER.antwortAltlieferant(uet))
        .isEqualTo(new Faellig(antwort, Optional.of(antwort.minusSeconds(3600))));
    assertThat(RECHNER.beendigung(uet)).isEqualTo(new Faellig(beendigung, Optional.empty()));
  }

  @ParameterizedTest(name = "APERAK auf {0} bis {1}")
  @CsvSource({
    "2026-11-23T10:00:00Z, 2026-11-23T10:45:00Z",
    "2026-11-27T22:30:00Z, 2026-11-27T23:15:00Z",
    "2026-11-28T22:50:00Z, 2026-11-29T11:00:00Z",
    "2026-11-27T23:05:00Z, 2026-11-29T11:00:00Z",
    "2026-11-28T23:10:00Z, 2026-11-28T23:55:00Z",
    "2026-10-24T21:50:00Z, 2026-10-25T11:00:00Z",
    "2026-03-28T12:00:00Z, 2026-03-29T10:00:00Z",
    "2026-12-24T10:00:00Z, 2026-12-24T10:45:00Z"
  })
  void aperakNach45MinutenUndSamstagsBisSonntagMittag(Instant uez, Instant faellig) {
    assertThat(RECHNER.aperak(uez))
        .isEqualTo(new Faellig(faellig, Optional.of(faellig.minusSeconds(900))));
  }

  @ParameterizedTest(name = "Zuordnungsende {0} mit {1}: fällig {2}, Erinnerung {3}")
  @CsvSource({
    "2026-11-25, IMS, 2026-11-30T23:00:00Z, 2026-11-29T23:00:00Z",
    "2026-11-25, KME_MME, 2026-12-23T23:00:00Z, 2026-12-22T23:00:00Z",
    "2026-11-25, UNBEKANNT, 2026-12-23T23:00:00Z, 2026-12-22T23:00:00Z",
    "2026-10-20, IMS, 2026-10-25T23:00:00Z, 2026-10-24T22:00:00Z",
    "2026-10-01, KME_MME, 2026-10-29T23:00:00Z, 2026-10-28T23:00:00Z",
    "2026-03-25, IMS, 2026-03-30T22:00:00Z, 2026-03-29T22:00:00Z",
    "2026-03-24, IMS, 2026-03-29T22:00:00Z, 2026-03-28T23:00:00Z",
    "2027-12-15, KME_MME, 2028-01-12T23:00:00Z, 2028-01-11T23:00:00Z"
  })
  void schlusswertBisEndeDesFuenftenBzw28Tags(
      LocalDate ende, Messtechnik messtechnik, Instant faellig, Instant erinnerung) {
    assertThat(RECHNER.schlusswert(ende, messtechnik))
        .isEqualTo(new Faellig(faellig, Optional.of(erinnerung)));
  }

  @Test
  void versandFuenfzehnMinutenNachAnlage() {
    var angelegt = Instant.parse("2026-11-23T08:00:00Z");

    assertThat(RECHNER.versand(angelegt))
        .isEqualTo(new Faellig(Instant.parse("2026-11-23T08:15:00Z"), Optional.empty()));
  }

  @Test
  void fehlendesKalenderjahrWirdZurLuecke() {
    var luecke = new KalenderLuecke(Year.of(2028));

    assertThat(RECHNER.antwortNetzbetreiber(Instant.parse("2027-12-30T12:00:00Z")))
        .isEqualTo(luecke);
    assertThat(RECHNER.antwortNetzbetreiber(Instant.parse("2027-12-29T23:30:00Z")))
        .isEqualTo(luecke);
    assertThat(RECHNER.anfrageBeendigung(LocalDate.of(2027, 12, 30))).isEqualTo(luecke);
    assertThat(RECHNER.antwortAltlieferant(LocalDate.of(2027, 12, 31))).isEqualTo(luecke);
    assertThat(RECHNER.beendigung(LocalDate.of(2028, 1, 3))).isEqualTo(luecke);
    assertThat(RECHNER.beendigung(LocalDate.of(2024, 12, 30)))
        .isEqualTo(new KalenderLuecke(Year.of(2024)));
  }

  @Test
  void aperakUndSchlusswertBrauchenKeinenKalender() {
    assertThat(RECHNER.aperak(Instant.parse("2028-01-08T10:00:00Z"))).isInstanceOf(Faellig.class);
    assertThat(RECHNER.schlusswert(LocalDate.of(2028, 6, 1), Messtechnik.IMS))
        .isInstanceOf(Faellig.class);
  }
}
