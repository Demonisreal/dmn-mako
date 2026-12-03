package de.dmnsoftware.mako.edifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.transport.internal.application.Annahme;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

@MakoIT
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=" + ParalleleEingaengeIT.LIEFERANT_ID,
      "mako.mandanten[0].marktpartner-ids[0]=" + ParalleleEingaengeIT.LIEFERANT_ID,
      "mako.edifact.parallele-lesungen=4",
      "spring.datasource.hikari.maximum-pool-size=4"
    })
class ParalleleEingaengeIT {

  static final String LIEFERANT_ID = "9900000000011";

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final MarktpartnerId LIEFERANT =
      new MarktpartnerId(LIEFERANT_ID, Vergabestelle.BDEW);

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }

  private final DateiAnnehmen annehmen;
  private final JdbcClient jdbc;

  @Autowired
  ParalleleEingaengeIT(DateiAnnehmen annehmen, JdbcClient jdbc) {
    this.annehmen = annehmen;
    this.jdbc = jdbc;
  }

  @Test
  void dreissigDateienNacheinanderWerdenAlleBeantwortet() {
    for (var datei : dateien(9000)) {
      assertThat(annehmen.annehmen(LIEFERANT_ID, datei, "test"))
          .isInstanceOf(Annahme.Angenommen.class);
    }

    alleBeantwortet();
  }

  @Test
  void dreissigDateienGleichzeitigWerdenAlleBeantwortet() throws Exception {
    List<Callable<Annahme>> eingaenge =
        dateien(9100).stream()
            .map(datei -> (Callable<Annahme>) () -> annehmen.annehmen(LIEFERANT_ID, datei, "test"))
            .toList();

    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      for (Future<Annahme> annahme : threads.invokeAll(eingaenge)) {
        assertThat(annahme.get()).isInstanceOf(Annahme.Angenommen.class);
      }
    }

    alleBeantwortet();
  }

  private static List<byte[]> dateien(long ersteSaat) {
    return LongStream.range(ersteSaat, ersteSaat + 30)
        .mapToObj(saat -> {
          var kennungen = new Testkennungen(saat);
          var netzbetreiber = kennungen.codenummer();
          var utilmd =
              new Eingangsnachrichten(kennungen, JETZT).gueltig(55078, netzbetreiber, LIEFERANT);
          return new Testinterchange(kennungen, JETZT).bytes(netzbetreiber, LIEFERANT, utilmd);
        })
        .toList();
  }

  private void alleBeantwortet() {
    await()
        .atMost(Duration.ofSeconds(90))
        .until(() -> zaehle("transport.ausgang") == 30 && offenePublikationen() == 0);
    assertThat(jdbc.sql("select ergebnis from pruefung.pruefergebnis").query(String.class).list())
        .hasSize(60)
        .containsOnly("VERARBEITBAR");
  }

  private long zaehle(String tabelle) {
    return jdbc.sql("select count(*) from " + tabelle).query(Long.class).single();
  }

  private long offenePublikationen() {
    return jdbc.sql(
            "select count(*) from ereignisse.event_publication where completion_date is null")
        .query(Long.class)
        .single();
  }
}
