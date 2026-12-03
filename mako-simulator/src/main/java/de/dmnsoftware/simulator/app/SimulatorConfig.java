package de.dmnsoftware.simulator.app;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.messstellenbetreiber.Messstellenbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Altlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Marktlokation;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Netzgebiet;
import de.dmnsoftware.simulator.netzbetreiber.Zuordnung;
import de.dmnsoftware.simulator.postfach.DateisystemPostfach;
import de.dmnsoftware.simulator.postfach.Postfach;
import de.dmnsoftware.simulator.schale.Schale;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Schweigen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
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
    var verhalten =
        new Verhalten(vorgaben.aperak(), antwortmodus(vorgaben), vorgaben.altlieferant());
    verhalten.umschalten(vorgaben.widerspruch());
    return verhalten;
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

  @Bean
  Messstellenbetreiber messstellenbetreiber(SimulatorProperties properties) {
    var gebiet = properties.netzgebiet();
    var messlokationen =
        gebiet.marktlokationen().stream()
            .filter(lokation -> lokation.melo() != null)
            .collect(
                Collectors.toMap(
                    SimulatorProperties.Lokation::id, SimulatorProperties.Lokation::melo));
    return new Messstellenbetreiber(
        Optional.ofNullable(properties.messstellenbetreiber()).orElse(gebiet.netzbetreiber()),
        messlokationen);
  }

  @Bean
  Schale schale(
      Netzbetreiber netzbetreiber,
      Altlieferant altlieferant,
      Messstellenbetreiber messstellenbetreiber,
      Verhalten verhalten,
      SimulatorProperties properties,
      Clock clock) {
    return new Schale(
        netzbetreiber,
        altlieferant,
        messstellenbetreiber,
        verhalten,
        properties.netzgebiet().netzbetreiber(),
        Set.copyOf(properties.austausch().erreichbar()),
        clock);
  }

  @Bean
  @ConditionalOnProperty("simulator.austausch.verzeichnis")
  Postfach postfach(SimulatorProperties properties) {
    var austausch = properties.austausch();
    return new DateisystemPostfach(austausch.verzeichnis(), austausch.hoechstgroesse().toBytes());
  }

  @Bean
  @ConditionalOnProperty("simulator.austausch.verzeichnis")
  Takt takt(Schale schale, Postfach postfach, SimulatorProperties properties, Clock clock) {
    return new Takt(schale, postfach, properties.austausch().abholung(), clock);
  }

  static Antwortmodus antwortmodus(
      SimulatorProperties.Anmeldemodus modus,
      Ablehnungscode code,
      Duration verspaetung,
      Kaputtart kaputt) {
    return switch (modus) {
      case NORMAL -> new Normal();
      case ABLEHNEN -> new Ablehnen(code);
      case VERSPAETET -> new Verspaetet(verspaetung);
      case SCHWEIGEN -> new Schweigen();
      case KAPUTT -> new Kaputt(kaputt);
    };
  }

  private static Antwortmodus antwortmodus(SimulatorProperties.Vorgaben vorgaben) {
    return antwortmodus(
        vorgaben.anmeldung(), vorgaben.ablehnungscode(), vorgaben.verspaetung(), vorgaben.kaputt());
  }
}
