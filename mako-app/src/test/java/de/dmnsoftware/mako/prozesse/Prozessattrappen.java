package de.dmnsoftware.mako.prozesse;

import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.application.Nachrichtenversand;
import de.dmnsoftware.mako.prozesse.internal.application.Prozess;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class Prozessattrappen {

  public static final List<UUID> AUFTRAEGE = new CopyOnWriteArrayList<>();

  @Bean
  Nachrichten nachrichten() {
    return (mandant, nachricht) -> Prozessumgebung.ROHLINGE.get(nachricht);
  }

  @Bean
  @Primary
  Nachrichtenversand nachrichtenversand() {
    return new Nachrichtenversand() {
      @Override
      public UUID anmeldung(Prozess.Beginn prozess, Anmeldung anmeldung) {
        var auftrag = UUID.randomUUID();
        AUFTRAEGE.add(auftrag);
        return auftrag;
      }

      @Override
      public UUID beendigungsantwort(Prozess.Ende prozess, String partnervorgang) {
        var auftrag = UUID.randomUUID();
        AUFTRAEGE.add(auftrag);
        return auftrag;
      }
    };
  }
}
