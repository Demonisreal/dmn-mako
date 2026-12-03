package de.dmnsoftware.simulator.app;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.simulator.netzbetreiber.Netzgebiet;
import de.dmnsoftware.simulator.netzbetreiber.Zuordnung;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Schweigen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.time.Duration;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SimulatorConfigTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SimulatorConfig.class)
          .withPropertyValues(
              "simulator.netzgebiet.netzbetreiber=9908153703376",
              "simulator.verhalten.aperak=SCHWEIGEN",
              "simulator.verhalten.anmeldung=NORMAL",
              "simulator.verhalten.ablehnungscode=A05",
              "simulator.verhalten.verspaetung=PT45M",
              "simulator.verhalten.kaputt=FREMDE_REFERENZ",
              "simulator.verhalten.altlieferant=WIDERSPRECHEN");

  static Stream<Arguments> anmeldemodi() {
    return Stream.of(
        Arguments.of("NORMAL", new Normal()),
        Arguments.of("ABLEHNEN", new Ablehnen(Ablehnungscode.A05)),
        Arguments.of("VERSPAETET", new Verspaetet(Duration.ofMinutes(45))),
        Arguments.of("SCHWEIGEN", new Schweigen()),
        Arguments.of("KAPUTT", new Kaputt(Kaputtart.FREMDE_REFERENZ)));
  }

  @ParameterizedTest
  @MethodSource("anmeldemodi")
  void anmeldemodusWirdZumAntwortmodus(String anmeldung, Antwortmodus erwartet) {
    runner
        .withPropertyValues("simulator.verhalten.anmeldung=" + anmeldung)
        .run(context -> {
          var verhalten = context.getBean(Verhalten.class);
          assertThat(verhalten.anmeldung()).isEqualTo(erwartet);
          assertThat(verhalten.aperak()).isEqualTo(Aperakmodus.SCHWEIGEN);
          assertThat(verhalten.altlieferant()).isEqualTo(Altlieferantmodus.WIDERSPRECHEN);
          assertThat(verhalten.widerspruch()).isEqualTo(Widerspruchsmodus.BEACHTEN);
        });
  }

  @Test
  void marktlokationenKommenMitUndOhneLieferant() {
    var kennungen = new Testkennungen(31);
    var belieferte = kennungen.malo().id();
    var freie = kennungen.malo().id();
    var lieferant = kennungen.codenummer().id();
    runner
        .withPropertyValues(
            "simulator.netzgebiet.marktlokationen[0].id=" + belieferte,
            "simulator.netzgebiet.marktlokationen[0].lieferant=" + lieferant,
            "simulator.netzgebiet.marktlokationen[0].seit=2026-01-01",
            "simulator.netzgebiet.marktlokationen[1].id=" + freie)
        .run(context -> {
          var gebiet = context.getBean(Netzgebiet.class);
          assertThat(gebiet.netzbetreiber()).isEqualTo("9908153703376");
          assertThat(gebiet.marktlokation(belieferte).orElseThrow().zuordnung())
              .contains(new Zuordnung(lieferant, LocalDate.of(2026, 1, 1)));
          assertThat(gebiet.marktlokation(freie).orElseThrow().zuordnung()).isEmpty();
        });
  }
}
