package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Regelwerk;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RegelwerkConfig.Regelquellen.class)
class RegelwerkConfig {

  @ConfigurationProperties("mako.pruefung")
  record Regelquellen(List<String> regeln) {}

  @Bean
  Regelwerk regelwerk(Regelquellen quellen, ResourceLoader ressourcen) {
    return new YamlRegelwerkLader(new PathMatchingResourcePatternResolver(ressourcen))
        .lade(quellen.regeln());
  }

  @Bean
  Formatversionswahl formatversionswahl(Regelwerk regelwerk) {
    return new Formatversionswahl(regelwerk);
  }
}
