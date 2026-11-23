package de.dmnsoftware.mako.messwerte.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.Testuhr;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ImportpostenWiedervorlageTest {

  private static final String MANDANT = "9900000000011";
  private static final Instant SPAETER = LieferungsverarbeitungTest.JETZT.plus(Duration.ofHours(2));

  private final Testlager lager = new Testlager();
  private final ImportpostenWiedervorlage wiedervorlage =
      new ImportpostenWiedervorlage(lager, new Testuhr(SPAETER));

  @Test
  void abgewiesenerPostenWirdSofortWiederFaellig() {
    var nachricht = UUID.randomUUID();
    lager.anlegen(
        new Neuerposten(
            MANDANT,
            nachricht,
            UUID.randomUUID(),
            "13025",
            Optional.of(Abweisungsgrund.EINHEIT_WIDERSPRICHT),
            LieferungsverarbeitungTest.JETZT));

    assertThat(wiedervorlage.erneutVerarbeiten(MANDANT, nachricht)).isTrue();

    var zeile = lager.zeile(nachricht);
    assertThat(zeile.toString()).isEqualTo("OFFEN 0");
    assertThat(zeile.posten.faelligUm()).isEqualTo(SPAETER);
    assertThat(wiedervorlage.erneutVerarbeiten(MANDANT, nachricht)).isFalse();
    assertThat(wiedervorlage.erneutVerarbeiten("9900000000029", nachricht)).isFalse();
  }
}
