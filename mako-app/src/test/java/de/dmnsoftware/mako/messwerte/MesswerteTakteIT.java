package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.internal.adapter.batch.Importlauf;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungsverarbeitung;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
@TestPropertySource(
    properties = {
      "mako.messwerte.takte.aktiv=true",
      "mako.messwerte.takte.import=200ms",
      "mako.ereignisse.neuzustellung.takt=200ms",
      "spring.datasource.hikari.maximum-pool-size=6"
    })
class MesswerteTakteIT {

  @MockitoSpyBean private Lieferungsverarbeitung verarbeitung;
  @MockitoSpyBean private FailedEventPublications gescheiterte;

  private final Einlieferung einlieferung;
  private final Importlauf importlauf;
  private final Partitionspflege partitionspflege;
  private final JdbcClient jdbc;
  private final DataSource quelle;

  @Autowired
  MesswerteTakteIT(
      Einlieferung einlieferung,
      Importlauf importlauf,
      Partitionspflege partitionspflege,
      JdbcClient jdbc,
      DataSource quelle) {
    this.einlieferung = einlieferung;
    this.importlauf = importlauf;
    this.partitionspflege = partitionspflege;
    this.jdbc = jdbc;
    this.quelle = quelle;
  }

  @Test
  void laufenderImportHaeltDieNeuzustellungNichtAuf() throws Exception {
    TestUmgebung.leeren(quelle);
    partitionspflege.pflegen();
    var imSchreiber = new CountDownLatch(1);
    var weiter = new CountDownLatch(1);
    doAnswer(
            aufruf -> {
              imSchreiber.countDown();
              weiter.await(30, TimeUnit.SECONDS);
              return aufruf.callRealMethod();
            })
        .when(verarbeitung)
        .verarbeite(any(), any());
    var kennungen = new Testkennungen(200);
    MarktpartnerId lieferant = kennungen.codenummer();
    einlieferung.einliefern(
        new Messwertnachrichten(kennungen, Einlieferung.BEGINN)
            .lastgangMarktlokation(
                kennungen.codenummer(),
                lieferant,
                kennungen.malo(),
                Instant.parse("2026-11-21T23:00:00Z"),
                List.of(BigDecimal.ONE)));

    assertThat(imSchreiber.await(10, TimeUnit.SECONDS)).isTrue();
    assertThat(importlauf.laeuft()).isTrue();
    clearInvocations(gescheiterte);

    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() -> verify(gescheiterte, atLeast(2)).resubmit(any()));
    assertThat(importlauf.laeuft()).isTrue();

    weiter.countDown();
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    jdbc.sql("select status from messwerte.importposten")
                        .query(String.class)
                        .single())
                .isEqualTo("ERLEDIGT"));
  }
}
