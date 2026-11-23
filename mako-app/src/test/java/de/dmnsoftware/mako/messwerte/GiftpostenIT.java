package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungen;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsleser;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
class GiftpostenIT {

  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");

  @MockitoSpyBean private Lieferungen lieferungen;
  @MockitoSpyBean private Zeitreihen zeitreihen;
  @MockitoSpyBean private Lieferungsleser lieferungsleser;

  private final Einlieferung einlieferung;
  private final Partitionspflege partitionspflege;
  private final Testuhr uhr;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(49);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten =
      new Messwertnachrichten(kennungen, Einlieferung.BEGINN);

  @Autowired
  GiftpostenIT(
      Einlieferung einlieferung,
      Partitionspflege partitionspflege,
      Testuhr uhr,
      JdbcClient jdbc,
      DataSource quelle) {
    this.einlieferung = einlieferung;
    this.partitionspflege = partitionspflege;
    this.uhr = uhr;
    this.jdbc = jdbc;
    this.quelle = quelle;
  }

  @BeforeEach
  void vorbereiten() {
    TestUmgebung.leeren(quelle);
    uhr.stellen(Einlieferung.BEGINN);
    partitionspflege.pflegen();
  }

  @Test
  void giftpostenUnterNeunundvierzigGutenScheitertNachDreiLaeufen(PublishedEvents ereignisse) {
    var gute = new ArrayList<UUID>();
    for (int i = 0; i < 24; i++) {
      gute.add(einlieferung.einliefern(lastgang()));
    }
    var gift = einlieferung.einliefern(lastgang());
    for (int i = 0; i < 25; i++) {
      gute.add(einlieferung.einliefern(lastgang()));
    }
    doThrow(new IllegalStateException("Gift"))
        .when(lieferungen)
        .anlegen(argThat(lieferung -> lieferung.kopf().nachricht().equals(gift)));

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.COMPLETED);

    assertThat(status()).containsExactlyInAnyOrder("ERLEDIGT 0:49", "OFFEN 1:1");
    assertThat(faelligUm(gift)).isEqualTo(Einlieferung.BEGINN.plus(Duration.ofMinutes(1)));

    uhr.vorstellen(Duration.ofMinutes(1));
    einlieferung.importieren();

    assertThat(status()).containsExactlyInAnyOrder("ERLEDIGT 0:49", "OFFEN 2:1");
    assertThat(faelligUm(gift)).isEqualTo(Einlieferung.BEGINN.plus(Duration.ofMinutes(6)));

    uhr.vorstellen(Duration.ofMinutes(5));
    einlieferung.importieren();

    assertThat(status()).containsExactlyInAnyOrder("ERLEDIGT 0:49", "FEHLGESCHLAGEN 3:1");
    assertThat(ereignisse.ofType(MesswerteImportiert.class)).hasSize(49);
    assertThat(ereignisse.ofType(MesswertlieferungAbgewiesen.class))
        .singleElement()
        .satisfies(abgewiesen -> {
          assertThat(abgewiesen.nachricht()).isEqualTo(gift);
          assertThat(abgewiesen.grund()).isEqualTo(Abweisungsgrund.TECHNISCH);
        });
    assertThat(
            jdbc.sql("select grund from messwerte.importposten where status = 'FEHLGESCHLAGEN'")
                .query(String.class)
                .single())
        .isEqualTo("TECHNISCH");
  }

  @Test
  void fehlerAusserhalbEinesPostensRolltDenGanzenChunkZurueck(PublishedEvents ereignisse) {
    for (int i = 0; i < 3; i++) {
      einlieferung.einliefern(lastgang());
    }
    doThrow(new CannotAcquireLockException("Sperre belegt"))
        .doCallRealMethod()
        .when(zeitreihen)
        .sperren(any());

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.FAILED);

    assertThat(status()).containsExactly("OFFEN 0:3");
    assertThat(zahl("select count(*) from messwerte.lieferung")).isZero();
    assertThat(zahl("select count(*) from messwerte.zeitreihe")).isZero();

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.COMPLETED);

    assertThat(status()).containsExactly("ERLEDIGT 0:3");
    assertThat(ereignisse.ofType(MesswerteImportiert.class)).hasSize(3);
  }

  @Test
  void fehlerBeimLesenTrifftNurDenEigenenPosten(PublishedEvents ereignisse) {
    var vorher = einlieferung.einliefern(lastgang());
    var ohneRohling = einlieferung.einliefernOhneRohling(lastgang());
    var datenbankfehler = einlieferung.einliefernMitDatenbankfehler(lastgang());
    var programmfehler = einlieferung.einliefern(lastgang());
    var nachher = einlieferung.einliefern(lastgang());
    doThrow(new IllegalStateException("Programmfehler"))
        .when(lieferungsleser)
        .lesen(any(), any(), eq(programmfehler), any());

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.COMPLETED);

    assertThat(posten(vorher)).isEqualTo("ERLEDIGT 0 ");
    assertThat(posten(nachher)).isEqualTo("ERLEDIGT 0 ");
    assertThat(posten(ohneRohling)).isEqualTo("ABGEWIESEN 0 TECHNISCH");
    assertThat(posten(datenbankfehler)).isEqualTo("ABGEWIESEN 0 TECHNISCH");
    assertThat(posten(programmfehler)).isEqualTo("OFFEN 1 IllegalStateException");
    assertThat(ereignisse.ofType(MesswerteImportiert.class)).hasSize(2);
    assertThat(ereignisse.ofType(MesswertlieferungAbgewiesen.class))
        .extracting(MesswertlieferungAbgewiesen::nachricht)
        .containsExactlyInAnyOrder(ohneRohling, datenbankfehler);
  }

  private String posten(UUID nachricht) {
    return jdbc.sql(
            """
            select status || ' ' || versuche || ' ' || coalesce(grund, '')
            from messwerte.importposten where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }

  private Mscons lastgang() {
    return nachrichten.lastgangMarktlokation(
        msb,
        lieferant,
        kennungen.malo(),
        TAG,
        List.of(BigDecimal.ONE, BigDecimal.TWO, BigDecimal.ONE, BigDecimal.ONE));
  }

  private List<String> status() {
    return jdbc.sql(
            """
            select status || ' ' || versuche || ':' || count(*)
            from messwerte.importposten group by status, versuche
            """)
        .query(String.class)
        .list();
  }

  private Instant faelligUm(UUID nachricht) {
    return jdbc.sql("select faellig_um from messwerte.importposten where nachricht_id = :nachricht")
        .param("nachricht", nachricht)
        .query(Timestamp.class)
        .single()
        .toInstant();
  }

  private int zahl(String sql) {
    return jdbc.sql(sql).query(Integer.class).single();
  }
}
