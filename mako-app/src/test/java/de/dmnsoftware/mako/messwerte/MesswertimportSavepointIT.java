package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doThrow;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.messwerte.internal.application.Postenausgang;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import({Einlieferung.Umgebung.class, MesswertimportSavepointIT.Abnehmer.class})
class MesswertimportSavepointIT {

  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Set<UUID> ANGEKOMMEN = ConcurrentHashMap.newKeySet();

  @TestConfiguration(proxyBeanMethods = false)
  static class Abnehmer {

    @Bean
    Zuhoerer zuhoerer() {
      return new Zuhoerer();
    }
  }

  static class Zuhoerer {

    @ApplicationModuleListener
    void importiert(MesswerteImportiert importiert) {
      ANGEKOMMEN.add(importiert.nachricht());
      throw new IllegalStateException("bleibt unerledigt in der Registry");
    }
  }

  @MockitoSpyBean private Importposten importposten;

  private final Einlieferung einlieferung;
  private final Partitionspflege partitionspflege;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(4711);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();

  @Autowired
  MesswertimportSavepointIT(
      Einlieferung einlieferung,
      Partitionspflege partitionspflege,
      JdbcClient jdbc,
      DataSource quelle) {
    this.einlieferung = einlieferung;
    this.partitionspflege = partitionspflege;
    this.jdbc = jdbc;
    this.quelle = quelle;
  }

  @BeforeEach
  void vorbereiten() {
    TestUmgebung.leeren(quelle);
    ANGEKOMMEN.clear();
    partitionspflege.pflegen();
  }

  @Test
  void gescheiterterPostenHinterlaesstWederEreignisNochDaten() {
    var nachrichten = new Messwertnachrichten(kennungen, Einlieferung.BEGINN);
    var erste = einlieferung.einliefern(lastgang(nachrichten));
    var gift = einlieferung.einliefern(lastgang(nachrichten));
    var dritte = einlieferung.einliefern(lastgang(nachrichten));
    doThrow(new IllegalStateException("Gift"))
        .when(importposten)
        .abschliessen(
            argThat(posten -> posten.nachricht().equals(gift)), isA(Postenausgang.Erledigt.class));

    var lauf = einlieferung.importieren();

    assertThat(lauf).isEqualTo(BatchStatus.COMPLETED);
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(ANGEKOMMEN).contains(erste, dritte));
    assertThat(ANGEKOMMEN).doesNotContain(gift);
    assertThat(registriert())
        .anyMatch(text -> text.contains(erste.toString()))
        .anyMatch(text -> text.contains(dritte.toString()))
        .noneMatch(text -> text.contains(gift.toString()));
    assertThat(lieferungen(gift)).isZero();
    assertThat(lieferungen(erste)).isOne();
    assertThat(messwerteDerLieferung(erste)).isEqualTo(4);
    assertThat(postenstatus(gift)).isEqualTo("OFFEN 1 IllegalStateException");
    assertThat(postenstatus(erste)).isEqualTo("ERLEDIGT 0 ");
    assertThat(postenstatus(dritte)).isEqualTo("ERLEDIGT 0 ");
  }

  private Mscons lastgang(Messwertnachrichten nachrichten) {
    return nachrichten.lastgangMarktlokation(
        msb,
        lieferant,
        kennungen.malo(),
        TAG,
        List.of(BigDecimal.ONE, BigDecimal.TWO, BigDecimal.ONE, BigDecimal.TEN));
  }

  private List<String> registriert() {
    return jdbc.sql("select serialized_event from ereignisse.event_publication")
        .query(String.class)
        .list();
  }

  private int lieferungen(UUID nachricht) {
    return jdbc.sql("select count(*) from messwerte.lieferung where nachricht_id = :nachricht")
        .param("nachricht", nachricht)
        .query(Integer.class)
        .single();
  }

  private int messwerteDerLieferung(UUID nachricht) {
    return jdbc.sql(
            """
            select count(*) from messwerte.messwert m
            join messwerte.lieferung l on l.id = m.lieferung_id
            where l.nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(Integer.class)
        .single();
  }

  private String postenstatus(UUID nachricht) {
    return jdbc.sql(
            """
            select status || ' ' || versuche || ' ' || coalesce(grund, '')
            from messwerte.importposten where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }
}
