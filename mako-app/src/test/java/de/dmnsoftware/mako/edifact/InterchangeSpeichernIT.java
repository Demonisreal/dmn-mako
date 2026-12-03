package de.dmnsoftware.mako.edifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.internal.application.Interchanges;
import de.dmnsoftware.mako.transport.internal.application.Annahme;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@MakoIT
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=" + InterchangeSpeichernIT.LIEFERANT_ID,
      "mako.mandanten[0].marktpartner-ids[0]=" + InterchangeSpeichernIT.LIEFERANT_ID
    })
class InterchangeSpeichernIT {

  static final String LIEFERANT_ID = "9900000000003";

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

  @MockitoSpyBean Interchanges interchanges;

  private final DateiAnnehmen annehmen;
  private final JdbcClient jdbc;

  @Autowired
  InterchangeSpeichernIT(DateiAnnehmen annehmen, JdbcClient jdbc) {
    this.annehmen = annehmen;
    this.jdbc = jdbc;
  }

  @AfterEach
  void offenePublikationNichtWeitergeben() {
    TestUmgebung.leeren();
  }

  @Test
  void scheitertDieZweiteNachrichtBleibtNichtsGespeichertUndDieZustellungOffen() {
    var kennungen = new Testkennungen(20261124);
    var netzbetreiber = kennungen.codenummer();
    var eingang = new Eingangsnachrichten(kennungen, JETZT);
    var datei =
        new Testinterchange(kennungen, JETZT)
            .bytes(
                netzbetreiber,
                LIEFERANT,
                eingang.gueltig(13025, netzbetreiber, LIEFERANT),
                eingang.gueltig(13025, netzbetreiber, LIEFERANT));
    doCallRealMethod()
        .doThrow(new IllegalStateException("Speichern der zweiten Nachricht gescheitert"))
        .when(interchanges)
        .nachrichtAnlegen(any(), any(), any(), any());

    var eingangId = ((Annahme.Angenommen) annehmen.annehmen(LIEFERANT_ID, datei, "test")).eingang();

    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> "FAILED".equals(statusDesEinlesens(eingangId)));
    assertThat(zaehle("select count(*) from edifact.interchange")).isZero();
    assertThat(zaehle("select count(*) from edifact.nachricht")).isZero();
    assertThat(
            zaehle(
                "select count(*) from ereignisse.event_publication"
                    + " where event_type like '%InterchangeGelesen%'"))
        .isZero();
  }

  private String statusDesEinlesens(UUID eingang) {
    return jdbc.sql(
            """
            select status from ereignisse.event_publication
            where listener_id like '%InterchangeEinlesen%' and serialized_event like :eingang
            """)
        .param("eingang", "%" + eingang + "%")
        .query(String.class)
        .optional()
        .orElse("");
  }

  private long zaehle(String abfrage) {
    return jdbc.sql(abfrage).query(Long.class).single();
  }
}
