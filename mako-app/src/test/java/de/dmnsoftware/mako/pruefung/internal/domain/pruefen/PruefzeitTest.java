package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pidangabe;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PruefzeitTest {

  @Test
  void schablonenpruefungBrichtJeGruppeAbWennDieZeitUm() {
    var rohling = Pruefumgebung.minimalnachricht(55078);
    var syntax = new Syntaxpruefer(Pruefumgebung.VERSION).pruefe(rohling);
    var abgelaufen =
        new Pruefzeit(
            Clock.offset(Clock.fixed(Pruefumgebung.JETZT, ZoneOffset.UTC), Duration.ofSeconds(1)),
            Pruefumgebung.JETZT);

    assertThatThrownBy(
            () -> ahb().pruefe("UTILMD", syntax, Pidangabe::empfaengerLieferant, abgelaufen))
        .isInstanceOf(Pruefzeit.Ueberschritten.class);
  }

  @Test
  void genauAnDerGrenzeWirdWeitergeprueft() {
    var rohling = Pruefumgebung.minimalnachricht(55078);
    var syntax = new Syntaxpruefer(Pruefumgebung.VERSION).pruefe(rohling);
    var grenze =
        new Pruefzeit(Clock.fixed(Pruefumgebung.JETZT, ZoneOffset.UTC), Pruefumgebung.JETZT);

    assertThat(ahb().pruefe("UTILMD", syntax, Pidangabe::empfaengerLieferant, grenze).vorfaelle())
        .singleElement()
        .isInstanceOf(Vorfallergebnis.Geprueft.class);
  }

  private static AhbPruefer ahb() {
    return new AhbPruefer(
        Pruefumgebung.VERSION,
        Pruefumgebung.minimalnachricht(55078).unb(),
        Pruefumgebung.JETZT,
        Trennzeichen.STANDARD);
  }

  @Test
  void unbegrenztLaeuftNieAb() {
    Pruefzeit.UNBEGRENZT.pruefe();

    assertThat(Pruefzeit.UNBEGRENZT.bis()).isEqualTo(Instant.MAX);
  }
}
