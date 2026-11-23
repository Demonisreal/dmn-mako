package de.dmnsoftware.mako.messwerte.internal.adapter;

import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Importregeln;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzgrenzen;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwertbildung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsleser;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Plausibilisierung;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Schwellen;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(Messwerteinstellungen.class)
class MesswerteConfig {

  @Bean
  Lieferungsleser lieferungsleser() {
    return new Lieferungsleser();
  }

  @Bean
  Plausibilisierung plausibilisierung(Messwerteinstellungen einstellungen) {
    var ausreisser = einstellungen.plausibilisierung().ausreisser();
    var sprung = einstellungen.plausibilisierung().verbrauchssprung();
    return new Plausibilisierung(
        new Schwellen(
            ausreisser.faktor(),
            ausreisser.abstand(),
            ausreisser.mindestwerte(),
            sprung.faktor(),
            sprung.abstand()));
  }

  @Bean
  Ersatzwertbildung ersatzwertbildung(Messwerteinstellungen einstellungen) {
    var ersatz = einstellungen.ersatzwerte();
    return new Ersatzwertbildung(new Ersatzgrenzen(ersatz.interpolation(), ersatz.vergleichstag()));
  }

  @Bean
  Importregeln importregeln(Messwerteinstellungen einstellungen) {
    return new Importregeln(
        einstellungen.storno().wartezeit(),
        einstellungen.partitionen().zurueck(),
        einstellungen.partitionen().voraus(),
        einstellungen.lueckenlauf().fenster());
  }

  @Bean
  MeterBinder postenbestand(Importposten importposten) {
    return registry -> {
      Gauge.builder("mako.messwerte.posten.offen", importposten, Importposten::offen)
          .register(registry);
      Gauge.builder(
              "mako.messwerte.posten.fehlgeschlagen", importposten, Importposten::fehlgeschlagen)
          .register(registry);
    };
  }
}
