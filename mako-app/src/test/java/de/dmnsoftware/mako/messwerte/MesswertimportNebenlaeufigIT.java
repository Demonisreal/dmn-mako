package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=6")
class MesswertimportNebenlaeufigIT {

  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");

  private final Einlieferung einlieferung;
  private final Importposten importposten;
  private final Partitionspflege partitionspflege;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(6);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten =
      new Messwertnachrichten(kennungen, Einlieferung.BEGINN);

  @Autowired
  MesswertimportNebenlaeufigIT(
      Einlieferung einlieferung,
      Importposten importposten,
      Partitionspflege partitionspflege,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      DataSource quelle) {
    this.einlieferung = einlieferung;
    this.importposten = importposten;
    this.partitionspflege = partitionspflege;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
    this.quelle = quelle;
  }

  @BeforeEach
  void vorbereiten() {
    TestUmgebung.leeren(quelle);
    partitionspflege.pflegen();
  }

  @Test
  void zweiTransaktionenBeanspruchenVerschiedenePosten() throws Exception {
    for (int i = 0; i < 4; i++) {
      einlieferung.einliefern(lastgang());
    }
    var erster = new CountDownLatch(1);
    var fertig = new CountDownLatch(1);
    var gehalten =
        CompletableFuture.supplyAsync(() ->
            transaktion.execute(status -> {
              var posten = importposten.beanspruchen(Einlieferung.BEGINN, 2);
              erster.countDown();
              warten(fertig);
              return posten;
            }));
    assertThat(erster.await(10, TimeUnit.SECONDS)).isTrue();

    var zweite = transaktion.execute(status -> importposten.beanspruchen(Einlieferung.BEGINN, 4));
    fertig.countDown();

    assertThat(gehalten.get()).hasSize(2);
    assertThat(zweite)
        .hasSize(2)
        .extracting(Posten::id)
        .doesNotContainAnyElementsOf(gehalten.get().stream().map(Posten::id).toList());
  }

  @Test
  void laufUebergehtPostenDieEineAndereInstanzGesperrtHat() throws Exception {
    var gesperrt = einlieferung.einliefern(lastgang());
    var frei = einlieferung.einliefern(lastgang());
    var gesperrtHalten = new CountDownLatch(1);
    var freigeben = new CountDownLatch(1);
    var andereInstanz =
        CompletableFuture.runAsync(() ->
            transaktion.executeWithoutResult(status -> {
              jdbc.sql(
                      "select id from messwerte.importposten where nachricht_id = :nachricht for update")
                  .param("nachricht", gesperrt)
                  .query(Long.class)
                  .single();
              gesperrtHalten.countDown();
              warten(freigeben);
            }));
    assertThat(gesperrtHalten.await(10, TimeUnit.SECONDS)).isTrue();

    einlieferung.importieren();

    assertThat(posten(frei)).isEqualTo("ERLEDIGT");
    assertThat(posten(gesperrt)).isEqualTo("OFFEN");

    freigeben.countDown();
    andereInstanz.get();
    einlieferung.importieren();

    assertThat(posten(gesperrt)).isEqualTo("ERLEDIGT");
  }

  private Mscons lastgang() {
    return nachrichten.lastgangMarktlokation(
        msb, lieferant, kennungen.malo(), TAG, List.of(BigDecimal.ONE, BigDecimal.TWO));
  }

  private String posten(UUID nachricht) {
    return jdbc.sql("select status from messwerte.importposten where nachricht_id = :nachricht")
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }

  private static void warten(CountDownLatch signal) {
    try {
      if (!signal.await(30, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Signal kam nicht");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
