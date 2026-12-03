package de.dmnsoftware.mako.plattform;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(Neuzustellung.Einstellungen.class)
class NeuzustellungConfig {

  @Bean
  Neuzustellung neuzustellung(
      FailedEventPublications gescheiterte,
      JdbcClient jdbc,
      Clock uhr,
      Neuzustellung.Einstellungen einstellungen,
      @Value("${mako.ereignisse.externalisierung-aufgeben-nach:P1D}") Duration aufgebenNach,
      MeterRegistry messwerte) {
    return new Neuzustellung(
        gescheiterte,
        new JdbcAufgegebeneEreignisse(jdbc, uhr),
        einstellungen,
        aufgebenNach,
        messwerte,
        uhr);
  }

  @Bean
  OffeneEreignisse offeneEreignisse(JdbcClient jdbc, Clock uhr) {
    return new OffeneEreignisse(jdbc, uhr);
  }
}
