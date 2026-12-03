package de.dmnsoftware.mako.prozesse.internal.application;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LieferanmeldungenTest {

  private static final Instant MONTAG = Instant.parse("2026-11-23T09:00:00Z");

  private final Prozessfakes fakes = new Prozessfakes(MONTAG);

  @Test
  void wiederholungMitGleichemInhaltLegtKeinenZweitenVorgangAn() {
    var anmeldung = anmeldung(neueMalo(), LocalDate.of(2026, 12, 1));

    var erste = annehmen("S1", "abc", anmeldung);
    var zweite = annehmen("S1", "abc", anmeldung);

    assertThat(zweite).isEqualTo(erste);
    assertThat(fakes.vorgaenge.prozesse).hasSize(1);
  }

  @Test
  void gleicherSchluesselMitAnderemInhaltWirdAbgewiesen() {
    annehmen("S2", "abc", anmeldung(neueMalo(), LocalDate.of(2026, 12, 1)));

    assertThatThrownBy(
            () -> annehmen("S2", "xyz", anmeldung(neueMalo(), LocalDate.of(2026, 12, 1))))
        .isInstanceOf(Lieferanmeldungen.AndererInhalt.class);
  }

  @Test
  void beginnVorDemFruehestenTagWirdAbgewiesen() {
    assertThatThrownBy(
            () -> annehmen("S3", "abc", anmeldung(neueMalo(), LocalDate.of(2026, 11, 24))))
        .isInstanceOfSatisfying(
            Lieferanmeldungen.ZuFrueh.class,
            zuFrueh ->
                assertThat(zuFrueh.fruehesterBeginn()).isEqualTo(LocalDate.of(2026, 11, 25)));
    assertThat(fakes.vorgaenge.prozesse).isEmpty();
  }

  @Test
  void fruehesterTagSelbstIstErlaubt() {
    assertThat(annehmen("S4", "abc", anmeldung(neueMalo(), LocalDate.of(2026, 11, 25))))
        .isNotNull();
  }

  @Test
  void ohneKalenderjahrGibtEsKeineAnmeldung() {
    fakes.uhr = Clock.fixed(Instant.parse("2040-03-01T09:00:00Z"), ZoneOffset.UTC);

    assertThatThrownBy(() -> annehmen("S5", "abc", anmeldung(neueMalo(), LocalDate.of(2040, 4, 1))))
        .isInstanceOf(Lieferanmeldungen.Kalenderluecke.class);
  }

  private UUID annehmen(String schluessel, String fingerabdruck, Anmeldung anmeldung) {
    return Mandantenkontext.mit(
        MANDANT, () -> fakes.lieferanmeldungen().annehmen(schluessel, fingerabdruck, anmeldung));
  }
}
