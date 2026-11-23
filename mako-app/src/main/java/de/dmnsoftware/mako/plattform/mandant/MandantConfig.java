package de.dmnsoftware.mako.plattform.mandant;

import org.hibernate.cfg.AvailableSettings;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class MandantConfig {

  @Bean
  HibernatePropertiesCustomizer mandantenaufloesung() {
    return eigenschaften ->
        eigenschaften.put(
            AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, new Mandantenaufloesung());
  }
}
