package de.dmnsoftware.mako.prozesse.internal.adapter;

import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
class ProzesseConfig {

  @Bean
  Fristenrechner fristenrechner(Werktagskalender kalender) {
    return new Fristenrechner(kalender);
  }
}
