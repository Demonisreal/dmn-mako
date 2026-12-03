package de.dmnsoftware.mako.prozesse;

import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import de.dmnsoftware.mako.pruefung.api.Ausgangspruefung;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
public class Prozessattrappen {

  @Bean
  Nachrichten nachrichten() {
    return (mandant, nachricht) -> Prozessumgebung.ROHLINGE.get(nachricht);
  }

  @Bean
  Ausgangspruefung ausgangspruefung() {
    return (mandant, utilmd) -> new Ausgangsbefund.Fehlerfrei("attrappe");
  }
}
