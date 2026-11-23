package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionen;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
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
class PartitionenIT {

  private final Partitionen partitionen;
  private final Partitionspflege partitionspflege;
  private final Einlieferung einlieferung;
  private final Testuhr uhr;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(2031);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();

  @Autowired
  PartitionenIT(
      Partitionen partitionen,
      Partitionspflege partitionspflege,
      Einlieferung einlieferung,
      Testuhr uhr,
      JdbcClient jdbc,
      TransactionTemplate transaktion,
      DataSource quelle) {
    this.partitionen = partitionen;
    this.partitionspflege = partitionspflege;
    this.einlieferung = einlieferung;
    this.uhr = uhr;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
    this.quelle = quelle;
  }

  @BeforeEach
  void vorbereiten() {
    TestUmgebung.leeren(quelle);
    uhr.stellen(Einlieferung.BEGINN);
  }

  @Test
  void pflegeIstWiederholbar() {
    partitionspflege.pflegen();

    assertThat(partitionspflege.pflegen()).isZero();
    assertThat(partitionen.vorhanden())
        .contains(YearMonth.of(2023, 11), YearMonth.of(2026, 11), YearMonth.of(2027, 2));
  }

  @Test
  void monatsgrenzenLiegenAufMitternachtInBerlin() {
    partitionen.anlegen(LocalDate.of(2026, 3, 15), LocalDate.of(2026, 10, 1));

    assertThat(grenzen("messwert_2026_03"))
        .isEqualTo("FOR VALUES FROM ('2026-02-28 23:00:00+00') TO ('2026-03-31 22:00:00+00')");
    assertThat(grenzen("messwert_2026_10"))
        .isEqualTo("FOR VALUES FROM ('2026-09-30 22:00:00+00') TO ('2026-10-31 23:00:00+00')");
  }

  @Test
  void hoechstensSechzigMonateJeAufruf() {
    assertThat(partitionen.anlegen(LocalDate.of(2040, 1, 1), LocalDate.of(2044, 12, 31)))
        .isEqualTo(60);
    assertThatThrownBy(
            () -> partitionen.anlegen(LocalDate.of(2045, 1, 1), LocalDate.of(2050, 1, 1)))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class, fehler -> assertThat(fehler.getSQLState()).isEqualTo("22023"));
    assertThatThrownBy(
            () -> partitionen.anlegen(LocalDate.of(2051, 2, 1), LocalDate.of(2051, 1, 1)))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void zweiGleichzeitigeAufrufeLegenJedePartitionEinmalAn() throws Exception {
    var start = new CountDownLatch(1);
    var erster = CompletableFuture.supplyAsync(() -> anlegenNach(start));
    var zweiter = CompletableFuture.supplyAsync(() -> anlegenNach(start));

    start.countDown();

    assertThat(erster.get() + zweiter.get()).isEqualTo(12);
    assertThat(partitionen.vorhanden()).filteredOn(monat -> monat.getYear() == 2055).hasSize(12);
  }

  @Test
  void fehlendePartitionImFensterStelltDenPostenZurueck() {
    var heute = Instant.parse("2031-06-15T08:00:00Z");
    uhr.stellen(heute);
    var nachrichten = new Messwertnachrichten(kennungen, heute);
    var lastgang =
        nachrichten.lastgangMarktlokation(
            msb,
            lieferant,
            kennungen.malo(),
            Instant.parse("2031-06-13T22:00:00Z"),
            List.of(BigDecimal.ONE, BigDecimal.TWO));
    var nachricht = einlieferung.einliefern(lastgang);

    einlieferung.importieren();

    assertThat(posten(nachricht)).isEqualTo("OFFEN");
    assertThat(partitionen.vorhanden()).contains(YearMonth.of(2031, 6));

    uhr.vorstellen(Duration.ofMinutes(5));
    einlieferung.importieren();

    assertThat(posten(nachricht)).isEqualTo("ERLEDIGT");
  }

  @Test
  void monatAusserhalbDesFenstersWirdAbgewiesen() {
    partitionspflege.pflegen();
    var nachrichten = new Messwertnachrichten(kennungen, Einlieferung.BEGINN);
    var alt =
        nachrichten.lastgangMarktlokation(
            msb,
            lieferant,
            kennungen.malo(),
            Instant.parse("2023-01-09T23:00:00Z"),
            List.of(BigDecimal.ONE));
    var nachricht = einlieferung.einliefern(alt);

    einlieferung.importieren();

    assertThat(posten(nachricht)).isEqualTo("ABGEWIESEN ZEITRAUM_AUSSERHALB_FENSTER");
  }

  private int anlegenNach(CountDownLatch start) {
    try {
      start.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
    return partitionen.anlegen(LocalDate.of(2055, 1, 1), LocalDate.of(2055, 12, 1));
  }

  private String grenzen(String partition) {
    return transaktion.execute(status -> {
      jdbc.sql("set local time zone 'UTC'").update();
      return jdbc.sql(
              """
              select pg_get_expr(c.relpartbound, c.oid)
              from pg_class c
              join pg_namespace n on n.oid = c.relnamespace
              where n.nspname = 'messwerte' and c.relname = :partition
              """)
          .param("partition", partition)
          .query(String.class)
          .single();
    });
  }

  private String posten(UUID nachricht) {
    return jdbc.sql(
            """
            select trim(status || ' ' || coalesce(grund, ''))
            from messwerte.importposten where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }
}
