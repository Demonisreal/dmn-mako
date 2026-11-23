package de.dmnsoftware.mako.plattform;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class UhrConfig {

  @Bean
  Clock uhr() {
    return Clock.systemUTC();
  }
}
