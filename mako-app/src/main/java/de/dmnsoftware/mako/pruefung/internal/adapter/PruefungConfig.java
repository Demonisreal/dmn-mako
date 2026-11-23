package de.dmnsoftware.mako.pruefung.internal.adapter;

import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PruefungConfig {

  @Bean
  Eingangsbewertung eingangsbewertung(
      Formatversionswahl wahl,
      Optional<Zuordnungsauskunft> zuordnung,
      Clock uhr,
      @Value("${mako.pruefung.pruefzeit}") Duration pruefzeit) {
    return new Eingangsbewertung(wahl, zuordnung, uhr, pruefzeit);
  }
}
