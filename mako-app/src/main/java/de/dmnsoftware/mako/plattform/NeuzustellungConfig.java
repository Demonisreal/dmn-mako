package de.dmnsoftware.mako.plattform;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(Neuzustellung.Einstellungen.class)
class NeuzustellungConfig {

  @Bean
  Neuzustellung neuzustellung(
      FailedEventPublications gescheiterte,
      Neuzustellung.Einstellungen einstellungen,
      MeterRegistry messwerte) {
    return new Neuzustellung(gescheiterte, einstellungen, messwerte);
  }
}
