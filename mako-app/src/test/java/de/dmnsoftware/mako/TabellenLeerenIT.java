package de.dmnsoftware.mako;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskDecorator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

@MakoIT
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TabellenLeerenIT {

  record Gegenlaeufig(UUID kennung) {}

  static final AtomicBoolean FERTIG = new AtomicBoolean();
  static volatile CountDownLatch ersteSperre;
  static volatile CountDownLatch weiter;

  private final ApplicationContext kontext;
  private final ApplicationEventPublisher ereignisse;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;

  @Autowired
  TabellenLeerenIT(
      ApplicationContext kontext,
      ApplicationEventPublisher ereignisse,
      TransactionTemplate transaktion,
      JdbcClient jdbc) {
    this.kontext = kontext;
    this.ereignisse = ereignisse;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
  }

  @TestConfiguration
  static class Hoerer {

    @Bean
    LangsamerHoerer langsamerHoerer(JdbcClient jdbc) {
      return new LangsamerHoerer(jdbc);
    }
  }

  static class LangsamerHoerer {

    private final JdbcClient jdbc;

    LangsamerHoerer(JdbcClient jdbc) {
      this.jdbc = jdbc;
    }

    @ApplicationModuleListener
    void sperren(Gegenlaeufig gegenlaeufig) throws InterruptedException {
      var tabellen = TestUmgebung.tabellen();
      jdbc.sql("lock table " + tabellen.getLast() + " in row exclusive mode").update();
      ersteSperre.countDown();
      weiter.await(10, TimeUnit.SECONDS);
      jdbc.sql("lock table " + tabellen.getFirst() + " in row exclusive mode").update();
      FERTIG.set(true);
    }
  }

  @Test
  void leerenWartetAufDenLaufendenListener() throws Exception {
    listenerAnhalten();

    var leeren =
        CompletableFuture.runAsync(
            () -> TabellenLeeren.leeren(kontext), Thread::startVirtualThread);
    await()
        .during(Duration.ofMillis(500))
        .atMost(Duration.ofSeconds(2))
        .until(() -> wartendeTruncates() == 0);
    weiter.countDown();
    leeren.get(15, TimeUnit.SECONDS);

    assertThat(FERTIG).isTrue();
    assertThat(offenePublikationen()).isZero();
  }

  @Test
  void leerenOhneWartenWiederholtNachDemDeadlock() throws Exception {
    var vorher = deadlocks();
    listenerAnhalten();

    var leeren = CompletableFuture.runAsync(TestUmgebung::leeren, Thread::startVirtualThread);
    await().atMost(Duration.ofSeconds(5)).until(() -> wartendeTruncates() > 0);
    weiter.countDown();
    leeren.get(15, TimeUnit.SECONDS);

    assertThat(offenePublikationen()).isZero();
    await().atMost(Duration.ofSeconds(5)).until(() -> deadlocks() > vorher);
  }

  @Test
  void derZaehlerUeberschreibtKeinenTaskDecoratorDerAnwendung() {
    assertThat(kontext.getBeansOfType(TaskDecorator.class)).isEmpty();
  }

  private void listenerAnhalten() throws InterruptedException {
    FERTIG.set(false);
    ersteSperre = new CountDownLatch(1);
    weiter = new CountDownLatch(1);
    transaktion.executeWithoutResult(
        _ -> ereignisse.publishEvent(new Gegenlaeufig(UUID.randomUUID())));
    assertThat(ersteSperre.await(5, TimeUnit.SECONDS)).isTrue();
  }

  private static long wartendeTruncates() {
    return JdbcClient.create(TestUmgebung.migration())
        .sql(
            """
            select count(*) from pg_stat_activity
            where datname = current_database() and wait_event_type = 'Lock'
              and query like 'truncate%'
            """)
        .query(Long.class)
        .single();
  }

  private static long deadlocks() {
    var jdbc = JdbcClient.create(TestUmgebung.migration());
    jdbc.sql("select pg_stat_clear_snapshot()").query(Object.class).optional();
    return jdbc.sql("select deadlocks from pg_stat_database where datname = current_database()")
        .query(Long.class)
        .single();
  }

  private long offenePublikationen() {
    return jdbc.sql("select count(*) from ereignisse.event_publication").query(Long.class).single();
  }
}
