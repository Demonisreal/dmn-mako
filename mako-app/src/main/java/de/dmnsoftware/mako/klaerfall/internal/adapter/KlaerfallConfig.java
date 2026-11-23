package de.dmnsoftware.mako.klaerfall.internal.adapter;

import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfrist;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class KlaerfallConfig {

  @Bean
  Klaerfrist klaerfrist(Werktagskalender kalender) {
    return new Klaerfrist(kalender);
  }
}
