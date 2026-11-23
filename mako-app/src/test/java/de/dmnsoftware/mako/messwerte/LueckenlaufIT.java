package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.application.Laufsperre;
import de.dmnsoftware.mako.messwerte.internal.application.Lueckenlauf;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=6")
class LueckenlaufIT {

  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  private final Einlieferung einlieferung;
  private final Lueckenlauf lueckenlauf;
  private final Laufsperre laufsperre;
  private final Partitionspflege partitionspflege;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(1200);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten =
      new Messwertnachrichten(kennungen, Einlieferung.BEGINN);

  @Autowired
  LueckenlaufIT(
      Einlieferung einlieferung,
      Lueckenlauf lueckenlauf,
      Laufsperre laufsperre,
      Partitionspflege partitionspflege,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      DataSource quelle) {
    this.einlieferung = einlieferung;
    this.lueckenlauf = lueckenlauf;
    this.laufsperre = laufsperre;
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
  void kurzeLueckeWirdGemeldetUndInterpoliert(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, TAG, "1.00", "1.00", "1.00", "1.00"));
    einlieferung.einliefern(lastgang(malo, TAG.plus(Duration.ofMinutes(90)), "2.50", "2.50"));
    einlieferung.importieren();

    assertThat(lueckenlauf.fuerMandant(lieferant.id())).isTrue();

    assertThat(ereignisse.ofType(MesswertUnplausibel.class))
        .singleElement()
        .satisfies(luecke -> {
          assertThat(luecke.regel()).isEqualTo(Plausibilitaetsregel.LUECKE);
          assertThat(luecke.beginn()).isEqualTo(TAG.plus(Duration.ofHours(1)));
          assertThat(luecke.ende()).isEqualTo(TAG.plus(Duration.ofMinutes(90)));
          assertThat(luecke.anzahl()).isEqualTo(2);
          assertThat(luecke.nachricht()).isEmpty();
          assertThat(luecke.geschlossen()).isFalse();
        });
    assertThat(ersatzwerte()).containsExactly("INTERPOLATION 1.50", "INTERPOLATION 2.00");
  }

  @Test
  void wiederholterLaufMeldetDieLueckeNichtNochmalUndSchliesstSieWennSieGefuelltIst(
      PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, TAG, "1", "1"));
    einlieferung.einliefern(lastgang(malo, TAG.plus(Duration.ofHours(1)), "1", "1"));
    einlieferung.importieren();
    lueckenlauf.fuerMandant(lieferant.id());
    lueckenlauf.fuerMandant(lieferant.id());

    assertThat(befunde()).containsExactly("LUECKE OFFEN");

    einlieferung.einliefern(lastgang(malo, TAG.plus(Duration.ofMinutes(30)), "1", "1"));
    einlieferung.importieren();
    lueckenlauf.fuerMandant(lieferant.id());

    assertThat(befunde()).containsExactly("LUECKE GESCHLOSSEN");
    assertThat(ereignisse.ofType(MesswertUnplausibel.class))
        .extracting(MesswertUnplausibel::geschlossen)
        .containsExactly(false, true);
  }

  @Test
  void langeLueckeNimmtDieWerteDerVorwoche() {
    var malo = kennungen.malo();
    var vorwoche = TAG.minus(Duration.ofDays(7));
    var bisZwei = new ArrayList<String>();
    for (int i = 0; i < 7 * 96 + 8; i++) {
      bisZwei.add(Integer.toString(i % 96));
    }
    einlieferung.einliefern(lastgang(malo, vorwoche, bisZwei.toArray(String[]::new)));
    var abSechs = new ArrayList<String>();
    for (int i = 24; i < 96; i++) {
      abSechs.add("7");
    }
    einlieferung.einliefern(
        lastgang(malo, TAG.plus(Duration.ofHours(6)), abSechs.toArray(String[]::new)));
    einlieferung.importieren();

    lueckenlauf.fuerMandant(lieferant.id());

    assertThat(ersatzwerte()).hasSize(16).allMatch(wert -> wert.startsWith("VERGLEICHSTAG"));
    assertThat(ersatzwerte().getFirst()).isEqualTo("VERGLEICHSTAG 8");
  }

  @Test
  void eineZweiteInstanzUeberspringtDenMandantenSolangeDieSperreBelegtIst(
      PublishedEvents ereignisse) throws Exception {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, TAG, "1", "1"));
    einlieferung.einliefern(lastgang(malo, TAG.plus(Duration.ofHours(1)), "1", "1"));
    einlieferung.importieren();
    var gesperrt = new CountDownLatch(1);
    var freigeben = new CountDownLatch(1);
    var andereInstanz =
        CompletableFuture.runAsync(() ->
            transaktion.executeWithoutResult(status -> {
              assertThat(laufsperre.lueckenlauf(lieferant.id())).isTrue();
              gesperrt.countDown();
              warten(freigeben);
            }));
    assertThat(gesperrt.await(10, TimeUnit.SECONDS)).isTrue();

    assertThat(lueckenlauf.fuerMandant(lieferant.id())).isFalse();
    assertThat(befunde()).isEmpty();

    freigeben.countDown();
    andereInstanz.get();
    var erster = CompletableFuture.supplyAsync(() -> lueckenlauf.fuerMandant(lieferant.id()));
    var zweiter = CompletableFuture.supplyAsync(() -> lueckenlauf.fuerMandant(lieferant.id()));
    erster.get();
    zweiter.get();

    assertThat(befunde()).containsExactly("LUECKE OFFEN");
    assertThat(ereignisse.ofType(MesswertUnplausibel.class)).hasSize(1);
  }

  private Mscons lastgang(MaloId malo, Instant beginn, String... werte) {
    var viertelstunden = new ArrayList<Mscons.Messwert>();
    for (int i = 0; i < werte.length; i++) {
      viertelstunden.add(
          nachrichten.viertelstunde(
              beginn.plus(VIERTELSTUNDE.multipliedBy(i)), new BigDecimal(werte[i])));
    }
    return nachrichten.lastgangMarktlokation(msb, lieferant, malo, viertelstunden);
  }

  private List<String> ersatzwerte() {
    return jdbc.sql("select verfahren || ' ' || wert from messwerte.ersatzwert order by beginn")
        .query(String.class)
        .list();
  }

  private List<String> befunde() {
    return jdbc.sql("select regel || ' ' || status from messwerte.befund order by id")
        .query(String.class)
        .list();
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
