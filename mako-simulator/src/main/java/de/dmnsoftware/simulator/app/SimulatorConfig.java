package de.dmnsoftware.simulator.app;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.netzbetreiber.Altlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Marktlokation;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Netzgebiet;
import de.dmnsoftware.simulator.netzbetreiber.Zuordnung;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Schweigen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SimulatorProperties.class)
class SimulatorConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  Werktagskalender werktagskalender() {
    return Werktagsdateien.laden();
  }

  @Bean
  Verhalten verhalten(SimulatorProperties properties) {
    var vorgaben = properties.verhalten();
    return new Verhalten(vorgaben.aperak(), antwortmodus(vorgaben), vorgaben.altlieferant());
  }

  @Bean
  Netzgebiet netzgebiet(SimulatorProperties properties) {
    var gebiet = properties.netzgebiet();
    var marktlokationen =
        gebiet.marktlokationen().stream()
            .map(lokation ->
                new Marktlokation(
                    lokation.id(),
                    Optional.ofNullable(lokation.lieferant())
                        .map(lieferant -> new Zuordnung(lieferant, lokation.seit())),
                    true))
            .toList();
    return new Netzgebiet(gebiet.netzbetreiber(), marktlokationen, Set.of());
  }

  @Bean
  Netzbetreiber netzbetreiber(
      Netzgebiet netzgebiet, Werktagskalender werktagskalender, Verhalten verhalten) {
    return new Netzbetreiber(
        netzgebiet,
        werktagskalender,
        verhalten,
        () -> UUID.randomUUID().toString().replace("-", ""));
  }

  @Bean
  Altlieferant altlieferant(Verhalten verhalten) {
    return new Altlieferant(verhalten);
  }

  private static Antwortmodus antwortmodus(SimulatorProperties.Vorgaben vorgaben) {
    return switch (vorgaben.anmeldung()) {
      case NORMAL -> new Normal();
      case ABLEHNEN -> new Ablehnen(vorgaben.ablehnungscode());
      case VERSPAETET -> new Verspaetet(vorgaben.verspaetung());
      case SCHWEIGEN -> new Schweigen();
      case KAPUTT -> new Kaputt(vorgaben.kaputt());
    };
  }
}
