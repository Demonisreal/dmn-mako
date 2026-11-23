package de.dmnsoftware.mako.edifact.internal.adapter;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.mako.edifact.internal.application.Mandantenregeln;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("mako")
record Edifactkonfiguration(@DefaultValue List<Mandant> mandanten, Edifact edifact)
    implements Mandantenregeln {

  record Mandant(String id, @DefaultValue List<String> marktpartnerIds) {

    Mandant {
      marktpartnerIds.forEach(Edifactkonfiguration::kennung);
    }
  }

  record Edifact(Duration lesezeit) {}

  @Override
  public Duration lesezeit() {
    return edifact.lesezeit();
  }

  @Override
  public List<MarktpartnerId> marktpartner(String mandant) {
    return mandanten.stream()
        .filter(eintrag -> eintrag.id().equals(mandant))
        .flatMap(eintrag -> eintrag.marktpartnerIds().stream())
        .map(Edifactkonfiguration::kennung)
        .toList();
  }

  private static MarktpartnerId kennung(String id) {
    if (id.startsWith("99")) {
      return new MarktpartnerId(id, Vergabestelle.BDEW);
    }
    return new MarktpartnerId(id, id.startsWith("98") ? Vergabestelle.DVGW : Vergabestelle.GS1);
  }
}
