package de.dmnsoftware.mako.prozesse.internal.adapter.kafka;

import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;

@Configuration(proxyBeanMethods = false)
class VorgangsereignisseNachKafka {

  static final String THEMA = "mako.vorgaenge.v1";

  @Bean
  EventExternalizationConfiguration vorgangsereignisse() {
    return EventExternalizationConfiguration.externalizing()
        .select(ereignis ->
            ereignis instanceof VorgangGestartet || ereignis instanceof VorgangAbgeschlossen)
        .route(
            VorgangGestartet.class,
            gestartet -> RoutingTarget.forTarget(THEMA).andKey(gestartet.vorgang().toString()))
        .route(
            VorgangAbgeschlossen.class,
            abgeschlossen ->
                RoutingTarget.forTarget(THEMA).andKey(abgeschlossen.vorgang().toString()))
        .build();
  }
}
