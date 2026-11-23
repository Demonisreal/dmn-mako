package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.internal.application.Annahmeregeln;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("mako")
record Mandantenkonfiguration(@DefaultValue List<Mandant> mandanten, @DefaultValue Eingang eingang)
    implements Annahmeregeln {

  record Mandant(String id) {}

  record Eingang(@DefaultValue("32MB") DataSize hoechstgroesse) {}

  @Override
  public boolean mandantBekannt(String mandant) {
    return mandanten.stream().anyMatch(eintrag -> eintrag.id().equals(mandant));
  }

  @Override
  public long hoechstgroesse() {
    return eingang.hoechstgroesse().toBytes();
  }
}
