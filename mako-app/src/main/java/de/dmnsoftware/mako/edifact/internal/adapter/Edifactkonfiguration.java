package de.dmnsoftware.mako.edifact.internal.adapter;

import de.dmnsoftware.mako.edifact.internal.application.Eingangsregeln;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("mako")
record Edifactkonfiguration(@DefaultValue List<Mandant> mandanten, Edifact edifact)
    implements Eingangsregeln {

  record Mandant(String id, List<String> marktpartnerIds) {}

  record Edifact(Duration lesezeit) {}

  @Override
  public Duration lesezeit() {
    return edifact.lesezeit();
  }

  @Override
  public Set<String> marktpartnerIds(String mandant) {
    return mandanten.stream()
        .filter(eintrag -> eintrag.id().equals(mandant))
        .flatMap(eintrag -> eintrag.marktpartnerIds().stream())
        .collect(Collectors.toUnmodifiableSet());
  }
}
