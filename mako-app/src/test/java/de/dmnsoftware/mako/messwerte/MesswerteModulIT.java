package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionOperations;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
class MesswerteModulIT {

  private static final VerarbeitbarerGeschaeftsvorfall LASTGANG =
      new VerarbeitbarerGeschaeftsvorfall(1, Optional.empty(), "13025");

  private final Einlieferung einlieferung;
  private final Partitionspflege partitionspflege;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(77);
  private final MarktpartnerId lieferant = kennungen.codenummer();

  @Autowired
  MesswerteModulIT(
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
    partitionspflege.pflegen();
  }

  @Test
  void gepruefteMsconsWirdZumPostenUndImportiert(Scenario scenario) {
    var nachrichten = new Messwertnachrichten(kennungen, Einlieferung.BEGINN);
    var nachricht =
        einlieferung.ablegen(
            nachrichten.lastgangMarktlokation(
                kennungen.codenummer(),
                lieferant,
                kennungen.malo(),
                Instant.parse("2026-11-21T23:00:00Z"),
                List.of(BigDecimal.ONE, BigDecimal.TWO)));
    var geprueft =
        new NachrichtGeprueft(
            UUID.randomUUID(),
            nachricht,
            UUID.randomUUID(),
            lieferant.id(),
            "MSCONS",
            LocalDate.of(2026, 10, 1),
            List.of(LASTGANG));

    scenario
        .publish(geprueft)
        .andWaitForStateChange(() -> posten(nachricht), Optional::isPresent)
        .andVerify(posten -> assertThat(posten).contains("OFFEN 13025"));
    scenario
        .stimulate(einlieferung::importieren)
        .andWaitForEventOfType(MesswerteImportiert.class)
        .toArriveAndVerify(importiert -> {
          assertThat(importiert.nachricht()).isEqualTo(nachricht);
          assertThat(posten(nachricht)).contains("ERLEDIGT 13025");
        });
  }

  @Test
  void ohneVerarbeitbarenVorfallOderAndererTypEntstehtKeinPosten(Scenario scenario) {
    var abgelehnt = geprueft("MSCONS", List.of());
    var utilmd =
        geprueft(
            "UTILMD", List.of(new VerarbeitbarerGeschaeftsvorfall(1, Optional.of("V1"), "55001")));
    var danach = geprueft("MSCONS", List.of(LASTGANG));

    scenario
        .stimulate((TransactionOperations transaktion, ApplicationEventPublisher ereignisse) -> {
          transaktion.executeWithoutResult(status -> {
            ereignisse.publishEvent(abgelehnt);
            ereignisse.publishEvent(utilmd);
            ereignisse.publishEvent(danach);
          });
        })
        .andWaitForStateChange(() -> posten(danach.nachricht()), Optional::isPresent)
        .andVerify(posten -> {
          assertThat(posten(abgelehnt.nachricht())).isEmpty();
          assertThat(posten(utilmd.nachricht())).isEmpty();
          assertThat(anzahlPosten()).isOne();
        });
  }

  @Test
  void mehrereGeschaeftsvorfaelleWerdenAbgewiesen(Scenario scenario) {
    var geprueft =
        geprueft(
            "MSCONS",
            List.of(LASTGANG, new VerarbeitbarerGeschaeftsvorfall(2, Optional.empty(), "13025")));

    scenario
        .publish(geprueft)
        .andWaitForEventOfType(MesswertlieferungAbgewiesen.class)
        .toArriveAndVerify(abgewiesen -> {
          assertThat(abgewiesen.nachricht()).isEqualTo(geprueft.nachricht());
          assertThat(abgewiesen.grund()).isEqualTo(Abweisungsgrund.MEHRERE_GESCHAEFTSVORFAELLE);
          assertThat(posten(geprueft.nachricht())).contains("ABGEWIESEN 13025");
        });
  }

  @Test
  void dasselbeEreignisZweimalErgibtEinenPosten(Scenario scenario) {
    var geprueft = geprueft("MSCONS", List.of(LASTGANG));

    scenario
        .publish(geprueft)
        .andWaitForStateChange(() -> posten(geprueft.nachricht()), Optional::isPresent)
        .andVerify(posten -> {});
    scenario
        .publish(geprueft)
        .andWaitForStateChange(this::anzahlPosten)
        .andVerify(anzahl -> assertThat(anzahl).isOne());
  }

  private NachrichtGeprueft geprueft(String typ, List<VerarbeitbarerGeschaeftsvorfall> vorfaelle) {
    return new NachrichtGeprueft(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        lieferant.id(),
        typ,
        LocalDate.of(2026, 10, 1),
        vorfaelle);
  }

  private Optional<String> posten(UUID nachricht) {
    return jdbc.sql(
            """
            select status || ' ' || pruefidentifikator
            from messwerte.importposten where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .optional();
  }

  private int anzahlPosten() {
    return jdbc.sql("select count(*) from messwerte.importposten").query(Integer.class).single();
  }
}
