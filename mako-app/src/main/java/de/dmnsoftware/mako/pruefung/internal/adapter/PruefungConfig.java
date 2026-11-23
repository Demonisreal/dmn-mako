package de.dmnsoftware.mako.pruefung.internal.adapter;

import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PruefungConfig {

  @Bean
  @ConditionalOnMissingBean
  Zuordnungsauskunft zuordnungsauskunft() {
    return (mandant, pid, absender, bezugsvorgang, malo, stichtag) ->
        new Zuordnungsbefund.NichtGeprueft("Zuordnungsprüfung folgt mit dem Lieferantenwechsel");
  }
}
