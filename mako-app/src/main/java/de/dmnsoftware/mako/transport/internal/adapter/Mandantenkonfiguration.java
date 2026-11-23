package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.internal.application.Mandanten;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("mako")
record Mandantenkonfiguration(@DefaultValue List<Mandant> mandanten) implements Mandanten {

  record Mandant(String id, List<String> marktpartnerIds) {}

  @Override
  public boolean bekannt(String mandant) {
    return mandanten.stream().anyMatch(eintrag -> eintrag.id().equals(mandant));
  }
}
