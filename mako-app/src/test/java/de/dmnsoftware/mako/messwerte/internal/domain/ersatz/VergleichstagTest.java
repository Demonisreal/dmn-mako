package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Stromtag;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VergleichstagTest {

  @ParameterizedTest(name = "{0} vergleicht mit {1}")
  @CsvSource({
    "2026-11-24T10:15:00Z, 2026-11-17T10:15:00Z",
    "2026-11-01T01:00:00Z, 2026-10-25T01:00:00Z",
    "2026-10-25T00:15:00Z, 2026-10-18T00:15:00Z",
    "2026-10-25T01:15:00Z, 2026-10-18T00:15:00Z",
    "2026-03-29T01:00:00Z, 2026-03-22T02:00:00Z",
    "2026-04-05T01:00:00Z, 2026-03-29T01:00:00Z"
  })
  void gleicheOrtszeitAmGleichenWochentagDerVorwoche(Instant beginn, Instant vergleich) {
    assertThat(Vergleichstag.fuer(beginn)).contains(vergleich);
  }

  @Test
  void fehlendeStundeAmVergleichstagEntfaellt() {
    assertThat(Vergleichstag.fuer(Instant.parse("2026-04-05T00:00:00Z"))).isEmpty();
    assertThat(Vergleichstag.fuer(Instant.parse("2026-04-05T00:45:00Z"))).isEmpty();
    assertThat(Vergleichstag.fuer(Instant.parse("2026-04-04T23:45:00Z"))).isPresent();
  }

  @Test
  void tagMit92ViertelstundenFindetFuerJedeViertelstundeEinenVergleich() {
    var tag = new Stromtag(LocalDate.of(2026, 3, 29));

    assertThat(viertelstundenMitVergleich(tag)).isEqualTo(92);
  }

  @Test
  void tagMit100ViertelstundenNimmtDieDoppelteStundeZweimal() {
    var tag = new Stromtag(LocalDate.of(2026, 10, 25));

    assertThat(viertelstundenMitVergleich(tag)).isEqualTo(100);
    assertThat(Vergleichstag.fuer(Instant.parse("2026-10-25T00:30:00Z")))
        .isEqualTo(Vergleichstag.fuer(Instant.parse("2026-10-25T01:30:00Z")));
  }

  @Test
  void bereichDerVorwocheUmfasstJedenVergleich() {
    var luecke =
        new Zeitraum(Instant.parse("2026-10-31T23:00:00Z"), Instant.parse("2026-11-02T23:00:00Z"));
    var bereich = Vergleichstag.bereich(luecke);

    for (var beginn = luecke.beginn();
        beginn.isBefore(luecke.ende());
        beginn = beginn.plus(Zeitraum.VIERTELSTUNDE)) {
      var vergleich = Vergleichstag.fuer(beginn).orElseThrow();
      assertThat(bereich.enthaelt(new Zeitraum(vergleich, vergleich.plus(Zeitraum.VIERTELSTUNDE))))
          .isTrue();
    }
  }

  private static int viertelstundenMitVergleich(Stromtag tag) {
    int anzahl = 0;
    for (var beginn = tag.beginn();
        beginn.isBefore(tag.ende());
        beginn = beginn.plus(Zeitraum.VIERTELSTUNDE)) {
      if (Vergleichstag.fuer(beginn).isPresent()) {
        anzahl++;
      }
    }
    return anzahl;
  }
}
