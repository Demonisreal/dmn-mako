package de.dmnsoftware.mako.plattform;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class WerktagskalenderConfig {

  @Bean
  Werktagskalender werktagskalender() {
    return Werktagsdateien.laden();
  }
}
