package de.dmnsoftware.mako.edifact.internal.adapter;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.mako.edifact.internal.application.Mandantenregeln;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("mako")
record Edifactkonfiguration(
    @DefaultValue List<Mandant> mandanten, Edifact edifact, @DefaultValue Eingang eingang)
    implements Mandantenregeln {

  record Mandant(String id, @DefaultValue List<String> marktpartnerIds) {

    Mandant {
      marktpartnerIds.forEach(Edifactkonfiguration::kennung);
    }
  }

  record Edifact(Duration lesezeit, @DefaultValue("4") int paralleleLesungen) {

    Edifact {
      if (paralleleLesungen < 1) {
        throw new IllegalArgumentException("Mindestens eine Lesung zur Zeit");
      }
    }
  }

  record Eingang(@DefaultValue("32MB") DataSize hoechstgroesse) {}

  @Override
  public Duration lesezeit() {
    return edifact.lesezeit();
  }

  @Override
  public int paralleleLesungen() {
    return edifact.paralleleLesungen();
  }

  @Override
  public LeseGrenzen lesegrenzen() {
    var standard = LeseGrenzen.STANDARD;
    return new LeseGrenzen(
        standard.segmentlaenge(),
        standard.elementeJeSegment(),
        standard.komponentenJeElement(),
        eingang.hoechstgroesse().toBytes(),
        standard.segmenteJeNachricht(),
        standard.nachrichtenJeInterchange());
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
