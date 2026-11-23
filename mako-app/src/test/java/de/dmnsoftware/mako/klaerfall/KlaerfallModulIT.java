package de.dmnsoftware.mako.klaerfall;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.PruefungFehlgeschlagen;
import de.dmnsoftware.mako.transport.api.DateiAbgewiesen;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionOperations;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
class KlaerfallModulIT {

  private static final Instant JETZT = Instant.parse("2026-11-27T09:30:00Z");

  private final JdbcClient jdbc;

  @Autowired
  KlaerfallModulIT(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock testuhr() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }

  @Test
  void abgelehnteUebertragungsdateiIstSyntaxfehlerAmInterchange(Scenario scenario) {
    var interchange = UUID.randomUUID();
    var abgelehnt =
        new PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt(
            UUID.randomUUID(), interchange, "demo", UUID.randomUUID());

    scenario
        .publish(abgelehnt)
        .andWaitForStateChange(() -> klaerfaelle(interchange), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen ->
            assertThat(zeilen)
                .singleElement()
                .satisfies(zeile -> {
                  assertThat(zeile)
                      .containsEntry("ursache", "SYNTAXFEHLER")
                      .containsEntry("prioritaet", "NORMAL")
                      .containsEntry("bezug_art", "INTERCHANGE")
                      .containsEntry("status", "OFFEN")
                      .containsEntry("mandant_id", "demo");
                  assertThat(((Timestamp) zeile.get("frist_um")).toInstant())
                      .isEqualTo(Instant.parse("2026-11-30T09:30:00Z"));
                }));
  }

  @Test
  void zuKlaerendeDateiUebernimmtGrundUndFrist(Scenario scenario) {
    var interchange = UUID.randomUUID();
    var faellig = Instant.parse("2026-11-27T15:00:00Z");

    scenario
        .publish(
            new PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung(
                UUID.randomUUID(),
                interchange,
                "demo",
                Klaerungsgrund.ABSENDER_NICHT_IM_KANAL,
                faellig))
        .andWaitForStateChange(() -> klaerfaelle(interchange), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen ->
            assertThat(zeilen)
                .singleElement()
                .satisfies(zeile ->
                    assertThat(zeile)
                        .containsEntry("ursache", "ABSENDER_NICHT_IM_KANAL")
                        .containsEntry("prioritaet", "HOCH")
                        .containsEntry("frist_um", Timestamp.from(faellig))));
  }

  @Test
  void abgelehnterGeschaeftsvorfallMitZuordnungscodeIstZuordnungFehlgeschlagen(Scenario scenario) {
    var nachricht = UUID.randomUUID();

    scenario
        .publish(
            new PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "demo",
                nachricht,
                1,
                Optional.of("V1"),
                UUID.randomUUID(),
                List.of("Z33")))
        .andWaitForStateChange(() -> klaerfaelle(nachricht), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen ->
            assertThat(zeilen)
                .singleElement()
                .satisfies(zeile ->
                    assertThat(zeile)
                        .containsEntry("ursache", "ZUORDNUNG_FEHLGESCHLAGEN")
                        .containsEntry("bezug_art", "NACHRICHT")
                        .containsEntry("code", "Z33")));
  }

  @Test
  void zweiGeschaeftsvorfaelleDerselbenNachrichtSindZweiKlaerfaelle(Scenario scenario) {
    var pruefergebnis = UUID.randomUUID();
    var nachricht = UUID.randomUUID();

    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  for (int position = 1; position <= 2; position++) {
                    ereignisse.publishEvent(
                        new PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt(
                            pruefergebnis,
                            UUID.randomUUID(),
                            "demo",
                            nachricht,
                            position,
                            Optional.empty(),
                            UUID.randomUUID(),
                            List.of("Z29")));
                  }
                })))
        .andWaitForStateChange(() -> klaerfaelle(nachricht), zeilen -> zeilen.size() == 2)
        .andVerify(zeilen ->
            assertThat(zeilen)
                .extracting(zeile -> zeile.get("ursache"))
                .containsOnly("AHB_FEHLER"));
  }

  @Test
  void dasselbeEreignisZweimalErgibtEinenKlaerfall(Scenario scenario) {
    var interchange = UUID.randomUUID();
    var abgelehnt =
        new PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt(
            UUID.randomUUID(), interchange, "demo", UUID.randomUUID());

    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  ereignisse.publishEvent(abgelehnt);
                  ereignisse.publishEvent(abgelehnt);
                })))
        .andWaitForStateChange(() -> offenePublikationen(interchange), anzahl -> anzahl == 0)
        .andVerify(anzahl -> {
          assertThat(klaerfaelle(interchange)).hasSize(1);
          assertThat(eintraege(interchange)).isEqualTo(1);
        });
  }

  @Test
  void zuGrosseDateiIstKlaerfallAmEingang(Scenario scenario) {
    var eingang = UUID.randomUUID();

    scenario
        .publish(
            new DateiAbgewiesen(
                UUID.randomUUID(),
                eingang,
                "demo",
                "netzbetreiber",
                "netzbetreiber/x.txt",
                99,
                JETZT))
        .andWaitForStateChange(() -> klaerfaelle(eingang), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen ->
            assertThat(zeilen)
                .singleElement()
                .satisfies(zeile ->
                    assertThat(zeile)
                        .containsEntry("ursache", "DATEI_ZU_GROSS")
                        .containsEntry("bezug_art", "EINGANG")));
  }

  @Test
  void jedeAnlageStehtImAuditLog(Scenario scenario) {
    var interchange = UUID.randomUUID();

    scenario
        .publish(
            new PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt(
                UUID.randomUUID(), interchange, "demo", UUID.randomUUID()))
        .andWaitForStateChange(() -> klaerfaelle(interchange), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen -> {
          var id = zeilen.getFirst().get("id").toString();
          assertThat(
                  jdbc.sql(
                          """
                          select tabelle, aktion, wer from klaerfall.audit_log
                          where schluessel in (:id, :eintrag) order by id
                          """)
                      .param("id", id)
                      .param("eintrag", id + "/1")
                      .query((zeile, nummer) ->
                          zeile.getString(1) + " " + zeile.getString(2) + " " + zeile.getString(3))
                      .list())
              .containsExactly("klaerfall INSERT system", "klaerfall_eintrag INSERT system");
        });
  }

  private static BiConsumer<TransactionOperations, ApplicationEventPublisher> inTransaktion(
      BiConsumer<TransactionOperations, ApplicationEventPublisher> arbeit) {
    return arbeit;
  }

  private List<Map<String, Object>> klaerfaelle(UUID bezug) {
    return jdbc.sql("select * from klaerfall.klaerfall_stand where bezug_id = :bezug")
        .param("bezug", bezug)
        .query()
        .listOfRows();
  }

  private int eintraege(UUID bezug) {
    return jdbc.sql(
            """
            select count(*) from klaerfall.klaerfall_eintrag e
            join klaerfall.klaerfall k on k.id = e.klaerfall_id
            where k.bezug_id = :bezug
            """)
        .param("bezug", bezug)
        .query(Integer.class)
        .single();
  }

  private int offenePublikationen(UUID bezug) {
    return jdbc.sql(
            """
            select count(*) from ereignisse.event_publication
            where completion_date is null and serialized_event like :bezug
            """)
        .param("bezug", "%" + bezug + "%")
        .query(Integer.class)
        .single();
  }
}
