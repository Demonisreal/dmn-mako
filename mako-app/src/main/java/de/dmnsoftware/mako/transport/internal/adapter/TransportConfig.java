package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.internal.adapter.dateisystem.Abholtakt;
import de.dmnsoftware.mako.transport.internal.adapter.dateisystem.DateisystemAustausch;
import de.dmnsoftware.mako.transport.internal.application.DateienAbholen;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({Mandantenkonfiguration.class, Transportkonfiguration.class})
class TransportConfig {

  @Bean
  DateisystemAustausch dateisystemAustausch(Transportkonfiguration konfiguration) {
    return new DateisystemAustausch(konfiguration.verzeichnis());
  }

  @Bean
  Abholtakt abholtakt(DateienAbholen abholen) {
    return new Abholtakt(abholen);
  }
}
