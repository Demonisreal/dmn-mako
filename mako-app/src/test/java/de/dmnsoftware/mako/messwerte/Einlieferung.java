package de.dmnsoftware.mako.messwerte;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.messwerte.internal.adapter.batch.Importlauf;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Neuerposten;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.batch.core.BatchStatus;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

final class Einlieferung {

  static final Instant BEGINN = Instant.parse("2026-11-23T08:15:00Z");

  private static final Map<UUID, Nachrichtenrohling> ROHLINGE = new ConcurrentHashMap<>();

  @TestConfiguration(proxyBeanMethods = false)
  static class Umgebung {

    @Bean
    Nachrichten nachrichten() {
      return (mandant, nachricht) -> ROHLINGE.get(nachricht);
    }

    @Bean
    @Primary
    Testuhr testuhr() {
      return new Testuhr(BEGINN);
    }

    @Bean
    Einlieferung einlieferung(Importposten importposten, Importlauf importlauf, Testuhr uhr) {
      return new Einlieferung(importposten, importlauf, uhr);
    }
  }

  private final Importposten importposten;
  private final Importlauf importlauf;
  private final Testuhr uhr;
  private final Testkennungen kennungen = new Testkennungen(20261123);

  Einlieferung(Importposten importposten, Importlauf importlauf, Testuhr uhr) {
    this.importposten = importposten;
    this.importlauf = importlauf;
    this.uhr = uhr;
  }

  UUID einliefern(Mscons mscons) {
    var nachricht = ablegen(mscons);
    importposten.anlegen(
        new Neuerposten(
            mscons.empfaenger().id(),
            nachricht,
            UUID.randomUUID(),
            mscons.pruefidentifikator().alsText(),
            Optional.empty(),
            uhr.instant()));
    return nachricht;
  }

  UUID ablegen(Mscons mscons) {
    var bytes =
        new Testinterchange(kennungen, uhr.instant().truncatedTo(ChronoUnit.MINUTES))
            .bytes(mscons.absender(), mscons.empfaenger(), mscons);
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var nachricht = UUID.randomUUID();
      ROHLINGE.put(nachricht, new Nachrichtensammler(leser).next());
      return nachricht;
    }
  }

  BatchStatus importieren() {
    return importlauf.starten();
  }
}
