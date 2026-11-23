package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.kalender.Stromtag;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungen;
import de.dmnsoftware.mako.messwerte.internal.application.Messwerte;
import de.dmnsoftware.mako.messwerte.internal.application.NeueLieferung;
import de.dmnsoftware.mako.messwerte.internal.application.NeueZeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungskopf;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryType;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

@Tag("last")
@EnabledIfSystemProperty(named = "mako.last.werte", matches = "[1-9][0-9]*")
@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = MesswerteLastIT.Lastumgebung.class)
@Import(Einlieferung.Umgebung.class)
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=6")
class MesswerteLastIT {

  private static final Path ERGEBNISSE = Path.of("target/last");
  private static final Instant MONATSANFANG = Instant.parse("2026-10-31T23:00:00Z");
  private static final int WERTE_JE_ZEITREIHE = 1000;
  private static final int LESEABFRAGEN = 200;

  static final class Lastumgebung
      implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final String POSTGRES_IMAGE =
        "postgres:18.7-alpine3.24@sha256:0115267ab5a509022df9319c77be365cef335adb71556c75f60f5360ee247e71";
    private static final long SPEICHER = 2L * 1024 * 1024 * 1024;
    private static final String APP_PASSWORT = "nur-test-mako-app";

    private static final PostgreSQLContainer POSTGRES =
        new PostgreSQLContainer(
                DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
            .withCopyFileToContainer(
                MountableFile.forHostPath(Path.of("../deploy/postgres/01-mako-app.sh")),
                "/docker-entrypoint-initdb.d/01-mako-app.sh")
            .withEnv("MAKO_DB_PASSWORD", APP_PASSWORT)
            .withCommand("postgres", "-c", "shared_buffers=256MB")
            .withCreateContainerCmdModifier(
                cmd -> cmd.withName("mako-last-postgres-" + UUID.randomUUID()))
            .withCreateContainerCmdModifier(
                cmd -> cmd.getHostConfig().withMemory(SPEICHER).withMemorySwap(SPEICHER));

    @Override
    public void initialize(ConfigurableApplicationContext context) {
      if (!POSTGRES.isRunning()) {
        POSTGRES.start();
        try {
          POSTGRES.execInContainer(
              "psql",
              "-U",
              POSTGRES.getUsername(),
              "-d",
              POSTGRES.getDatabaseName(),
              "-c",
              "grant pg_checkpoint to mako_app");
        } catch (IOException e) {
          throw new IllegalStateException(e);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException(e);
        }
      }
      TestPropertyValues.of(
              Map.of(
                  "spring.datasource.url",
                  POSTGRES.getJdbcUrl(),
                  "spring.datasource.username",
                  "mako_app",
                  "spring.datasource.password",
                  APP_PASSWORT))
          .applyTo(context);
    }
  }

  private record Messung(String szenario, Map<String, Object> werte) {}

  private final Zeitreihen zeitreihen;
  private final Lieferungen lieferungen;
  private final Messwerte messwerte;
  private final Partitionspflege partitionspflege;
  private final Einlieferung einlieferung;
  private final MeterRegistry registry;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final JsonMapper json;
  private final int anzahl = Integer.getInteger("mako.last.werte");
  private final Testkennungen kennungen = new Testkennungen(1_000_000);
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final MarktpartnerId msb = kennungen.codenummer();

  @Autowired
  MesswerteLastIT(
      Zeitreihen zeitreihen,
      Lieferungen lieferungen,
      Messwerte messwerte,
      Partitionspflege partitionspflege,
      Einlieferung einlieferung,
      MeterRegistry registry,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      DataSource quelle,
      JsonMapper json) {
    this.zeitreihen = zeitreihen;
    this.lieferungen = lieferungen;
    this.messwerte = messwerte;
    this.partitionspflege = partitionspflege;
    this.einlieferung = einlieferung;
    this.registry = registry;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
    this.quelle = quelle;
    this.json = json;
  }

  @Test
  void l1SchreibpfadDirekt() throws IOException {
    vorbereiten();
    heapSpitzeZuruecksetzen();
    var wal = walPosition();
    var start = System.nanoTime();

    var summe = schreiben(anzahl);

    var dauer = Duration.ofNanos(System.nanoTime() - start);
    assertThat(zahl("select count(*) from messwerte.messwert")).isEqualTo(anzahl);
    assertThat(
            zahl(
                "select count(*) from (select distinct zeitreihe_id, beginn, version from messwerte.messwert) d"))
        .isEqualTo(anzahl);
    assertThat(
            jdbc.sql("select sum(wert) from messwerte.messwert").query(BigDecimal.class).single())
        .isEqualByComparingTo(summe);
    var messung = speicher("l1", dauer, anzahl);
    messung.werte().put("walBytes", walSeit(wal));
    messung.werte().put("heapSpitzeBytes", heapSpitze());
    ablegen(messung);
  }

  @Test
  void l2ImportVomPostenBisZumEreignis() throws IOException {
    vorbereiten();
    int tage = Math.max(1, anzahl / 96);
    var nachrichten = new Messwertnachrichten(kennungen, Einlieferung.BEGINN);
    var vorher =
        registry.counter("mako.messwerte.importiert", "art", Messwertart.LASTGANG.name()).count();
    var lastgang = new ArrayList<BigDecimal>();
    for (int i = 0; i < 96; i++) {
      lastgang.add(wert(i));
    }
    for (int i = 0; i < tage; i++) {
      einlieferung.einliefern(
          nachrichten.lastgangMarktlokation(
              msb,
              lieferant,
              kennungen.malo(),
              new Stromtag(LocalDate.of(2026, 11, 1).plusDays(i % 20)).beginn(),
              lastgang));
    }
    heapSpitzeZuruecksetzen();
    var wal = walPosition();
    var start = System.nanoTime();

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.COMPLETED);

    var dauer = Duration.ofNanos(System.nanoTime() - start);
    assertThat(zahl("select count(*) from messwerte.importposten where status = 'ERLEDIGT'"))
        .isEqualTo(tage);
    assertThat(zahl("select count(*) from messwerte.messwert")).isEqualTo(tage * 96);
    assertThat(
            registry
                    .counter("mako.messwerte.importiert", "art", Messwertart.LASTGANG.name())
                    .count()
                - vorher)
        .isEqualTo(tage);
    var messung = speicher("l2", dauer, tage * 96);
    messung.werte().put("lieferungen", tage);
    messung.werte().put("postenJeSekunde", tage * 1000L / Math.max(1, dauer.toMillis()));
    messung.werte().put("walBytes", walSeit(wal));
    messung.werte().put("heapSpitzeBytes", heapSpitze());
    ablegen(messung);
  }

  @Test
  void l3LesenEinesTages() throws IOException {
    vorbereiten();
    schreiben(anzahl);
    var reihen = jdbc.sql("select id from messwerte.zeitreihe").query(Long.class).list();
    var zufall = new Random(3);
    var dauern = new ArrayList<Long>();

    for (int i = 0; i < LESEABFRAGEN; i++) {
      var tag = new Stromtag(LocalDate.of(2026, 11, 1).plusDays(zufall.nextInt(10)));
      var reihe = reihen.get(zufall.nextInt(reihen.size()));
      var start = System.nanoTime();
      messwerte.aktuelle(reihe, new Zeitraum(tag.beginn(), tag.ende()));
      dauern.add(System.nanoTime() - start);
    }

    dauern.sort(Long::compare);
    var plan =
        String.join(
            "\n",
            jdbc.sql(
                    """
                    explain (analyze, buffers)
                    select distinct on (beginn) beginn, status, wert from messwerte.messwert
                    where zeitreihe_id = :reihe and beginn >= :beginn and beginn < :ende
                    order by beginn, version desc
                    """)
                .param("reihe", reihen.getFirst())
                .param("beginn", Timestamp.from(MONATSANFANG.plus(Duration.ofDays(2))))
                .param("ende", Timestamp.from(MONATSANFANG.plus(Duration.ofDays(3))))
                .query(String.class)
                .list());
    assertThat(plan.lines().filter(zeile -> zeile.contains(" on messwert_")).count()).isOne();
    var messung = new Messung("l3", new LinkedHashMap<>());
    messung.werte().put("abfragen", LESEABFRAGEN);
    messung.werte().put("p50Mikrosekunden", dauern.get(LESEABFRAGEN / 2) / 1000);
    messung.werte().put("p95Mikrosekunden", dauern.get(LESEABFRAGEN * 95 / 100) / 1000);
    messung.werte().put("plan", plan);
    ablegen(messung);
  }

  private void vorbereiten() {
    TestUmgebung.leeren(quelle);
    partitionspflege.pflegen();
    jdbc.sql("checkpoint").update();
  }

  private BigDecimal schreiben(int werte) {
    var summe = BigDecimal.ZERO;
    int reihen = Math.max(1, werte / WERTE_JE_ZEITREIHE);
    for (int r = 0; r < reihen; r++) {
      int vonHier = r * WERTE_JE_ZEITREIHE;
      int bisHier = r == reihen - 1 ? werte : vonHier + WERTE_JE_ZEITREIHE;
      var reihe = new ArrayList<Viertelstundenwert>();
      for (int i = vonHier; i < bisHier; i++) {
        var wert = wert(i);
        summe = summe.add(wert);
        reihe.add(
            new Viertelstundenwert(
                MONATSANFANG.plus(Zeitraum.VIERTELSTUNDE.multipliedBy(i - vonHier)),
                Messwertstatus.WAHR,
                wert,
                List.of()));
      }
      var malo = kennungen.malo().id();
      transaktion.executeWithoutResult(status -> {
        var zeitreihe =
            zeitreihen
                .anlegen(
                    List.of(
                        new NeueZeitreihe(
                            new Zeitreihenschluessel(
                                lieferant.id(), Messwertart.LASTGANG, malo, "1-1:1.29.0", ""),
                            "KWH")),
                    Einlieferung.BEGINN)
                .getFirst();
        var lieferung =
            lieferungen
                .anlegen(
                    new NeueLieferung(
                        new Lieferungskopf(
                            lieferant.id(),
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "13025",
                            msb.id(),
                            "L" + UUID.randomUUID(),
                            Einlieferung.BEGINN),
                        Optional.of(malo),
                        Messwertart.LASTGANG.name(),
                        "IMPORTIERT",
                        Optional.empty(),
                        "0".repeat(64),
                        Einlieferung.BEGINN))
                .orElseThrow();
        messwerte.anhaengen(zeitreihe, lieferung, Einlieferung.BEGINN, reihe);
      });
    }
    return summe;
  }

  private static BigDecimal wert(int i) {
    return BigDecimal.valueOf((i * 7919L) % 100_000, 3);
  }

  private Messung speicher(String szenario, Duration dauer, int werte) {
    var groessen =
        jdbc.sql(
                """
                select coalesce(sum(pg_table_size(relid)), 0) as tabelle,
                       coalesce(sum(pg_indexes_size(relid)), 0) as indizes,
                       count(*) as partitionen
                from pg_partition_tree('messwerte.messwert')
                where isleaf and pg_relation_size(relid) > 0
                """)
            .query((zeile, nummer) ->
                new long[] {
                  zeile.getLong("tabelle"), zeile.getLong("indizes"), zeile.getLong("partitionen")
                })
            .single();
    var messung = new Messung(szenario, new LinkedHashMap<>());
    messung.werte().put("werte", werte);
    messung.werte().put("dauerMillis", dauer.toMillis());
    messung.werte().put("werteJeSekunde", werte * 1000L / Math.max(1, dauer.toMillis()));
    messung.werte().put("tabelleBytes", groessen[0]);
    messung.werte().put("indexBytes", groessen[1]);
    messung.werte().put("bytesJeWert", (groessen[0] + groessen[1]) / Math.max(1, werte));
    messung.werte().put("partitionen", groessen[2]);
    return messung;
  }

  private String walPosition() {
    return jdbc.sql("select pg_current_wal_lsn()::text").query(String.class).single();
  }

  private long walSeit(String position) {
    return jdbc.sql(
            "select pg_wal_lsn_diff(pg_current_wal_lsn(), cast(:position as pg_lsn))::bigint")
        .param("position", position)
        .query(Long.class)
        .single();
  }

  private static void heapSpitzeZuruecksetzen() {
    ManagementFactory.getMemoryPoolMXBeans().stream()
        .filter(pool -> pool.getType() == MemoryType.HEAP)
        .forEach(pool -> pool.resetPeakUsage());
  }

  private static long heapSpitze() {
    return ManagementFactory.getMemoryPoolMXBeans().stream()
        .filter(pool -> pool.getType() == MemoryType.HEAP)
        .mapToLong(pool -> pool.getPeakUsage().getUsed())
        .sum();
  }

  private void ablegen(Messung messung) throws IOException {
    messung.werte().put("gemessenUm", Instant.now().toString());
    Files.createDirectories(ERGEBNISSE);
    Files.writeString(
        ERGEBNISSE.resolve(messung.szenario() + ".json"),
        json.writerWithDefaultPrettyPrinter().writeValueAsString(messung.werte()));
  }

  private long zahl(String sql) {
    return jdbc.sql(sql).query(Long.class).single();
  }
}
