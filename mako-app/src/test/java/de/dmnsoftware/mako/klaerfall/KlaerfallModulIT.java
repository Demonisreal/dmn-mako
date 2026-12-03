package de.dmnsoftware.mako.klaerfall;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.prozesse.api.FristAbgelaufen;
import de.dmnsoftware.mako.prozesse.api.FristLaeuftAb;
import de.dmnsoftware.mako.prozesse.api.Fristart;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.VorgangWiedereroeffnet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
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
  private static final String ABGELEHNT_A07 = "Vorgang abgeschlossen: ABGELEHNT A07";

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
                List.of("Z33"),
                Optional.empty()))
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
                            List.of("Z29"),
                            Optional.empty()));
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
  void vorgangInKlaerungUebernimmtGrundPrioritaetUndCode(Scenario scenario) {
    var vorgang = UUID.randomUUID();

    scenario
        .publish(
            new VorgangInKlaerung(
                UUID.randomUUID(),
                "9900000000011",
                vorgang,
                de.dmnsoftware.mako.prozesse.api.Klaerungsgrund.ANMELDUNG_ABGELEHNT,
                de.dmnsoftware.mako.prozesse.api.Prioritaet.HOCH,
                Optional.of("A07"),
                JETZT,
                Optional.empty(),
                Optional.empty()))
        .andWaitForStateChange(() -> klaerfaelle(vorgang), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen ->
            assertThat(zeilen)
                .singleElement()
                .satisfies(zeile ->
                    assertThat(zeile)
                        .containsEntry("ursache", "ANMELDUNG_ABGELEHNT")
                        .containsEntry("prioritaet", "HOCH")
                        .containsEntry("bezug_art", "VORGANG")
                        .containsEntry("code", "A07")));
  }

  @Test
  void nurEigeneFristenWerdenZumKlaerfall(Scenario scenario) {
    var eigene = UUID.randomUUID();
    var fremde = UUID.randomUUID();
    var faellig = Instant.parse("2026-11-27T08:00:00Z");

    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  ereignisse.publishEvent(
                      new FristAbgelaufen(
                          UUID.randomUUID(),
                          "9900000000011",
                          eigene,
                          UUID.randomUUID(),
                          Fristart.ANTWORT_LFA,
                          faellig,
                          true));
                  ereignisse.publishEvent(
                      new FristAbgelaufen(
                          UUID.randomUUID(),
                          "9900000000011",
                          fremde,
                          UUID.randomUUID(),
                          Fristart.ANTWORT_NB,
                          faellig,
                          false));
                  ereignisse.publishEvent(
                      new FristLaeuftAb(
                          UUID.randomUUID(),
                          "9900000000011",
                          fremde,
                          UUID.randomUUID(),
                          Fristart.ANTWORT_NB,
                          faellig,
                          false));
                })))
        .andWaitForStateChange(
            () -> offenePublikationen(fremde) + offenePublikationen(eigene), anzahl -> anzahl == 0)
        .andVerify(anzahl -> {
          assertThat(klaerfaelle(eigene))
              .singleElement()
              .satisfies(zeile ->
                  assertThat(zeile)
                      .containsEntry("ursache", "FRIST_ABGELAUFEN")
                      .containsEntry("prioritaet", "HOCH")
                      .containsEntry("code", "ANTWORT_LFA")
                      .containsEntry("frist_um", Timestamp.from(faellig)));
          assertThat(klaerfaelle(fremde)).isEmpty();
        });
  }

  @Test
  void abschlussHaengtEinenHinweisAnDenOffenenKlaerfall(Scenario scenario) {
    var vorgang = UUID.randomUUID();
    var abschluss =
        new VorgangAbgeschlossen(
            UUID.randomUUID(),
            "9900000000011",
            vorgang,
            Vorgangsart.LIEFERBEGINN,
            "12345678913",
            Vorgangsergebnis.ZUGEORDNET,
            Optional.empty(),
            JETZT);

    scenario
        .publish(
            new VorgangInKlaerung(
                UUID.randomUUID(),
                "9900000000011",
                vorgang,
                de.dmnsoftware.mako.prozesse.api.Klaerungsgrund.ANTWORT_NB_FEHLT,
                de.dmnsoftware.mako.prozesse.api.Prioritaet.NORMAL,
                Optional.empty(),
                JETZT,
                Optional.empty(),
                Optional.empty()))
        .andWaitForStateChange(() -> klaerfaelle(vorgang), zeilen -> !zeilen.isEmpty())
        .andVerify(zeilen -> {});
    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  ereignisse.publishEvent(abschluss);
                  ereignisse.publishEvent(abschluss);
                })))
        .andWaitForStateChange(() -> eintraege(vorgang), anzahl -> anzahl == 2)
        .andVerify(anzahl ->
            assertThat(
                    jdbc.sql(
                            """
                            select e.begruendung from klaerfall.klaerfall_eintrag e
                            join klaerfall.klaerfall k on k.id = e.klaerfall_id
                            where k.bezug_id = :vorgang and e.art = 'HINWEIS'
                            """)
                        .param("vorgang", vorgang)
                        .query(String.class)
                        .list())
                .containsExactly("Vorgang abgeschlossen: ZUGEORDNET"));
  }

  @Test
  void abschlussImSelbenSchrittStehtAmKlaerfallAuchWennErVorherVerarbeitetWurde(Scenario scenario) {
    var vorgang = UUID.randomUUID();
    var abschluss = abgelehnt(vorgang);

    scenario
        .publish(abschluss)
        .andWaitForStateChange(() -> offenePublikationen(vorgang), anzahl -> anzahl == 0)
        .andVerify(_ -> {});
    scenario
        .publish(ablehnungMit(abschluss))
        .andWaitForStateChange(() -> offenePublikationen(vorgang), anzahl -> anzahl == 0)
        .andVerify(_ -> assertThat(hinweise(vorgang)).containsExactly(ABGELEHNT_A07));
  }

  @Test
  void klaerungUndAbschlussInEinerTransaktionErgebenGenauEinenHinweis(Scenario scenario) {
    var vorgang = UUID.randomUUID();
    var abschluss = abgelehnt(vorgang);

    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  ereignisse.publishEvent(ablehnungMit(abschluss));
                  ereignisse.publishEvent(abschluss);
                })))
        .andWaitForStateChange(() -> offenePublikationen(vorgang), anzahl -> anzahl == 0)
        .andVerify(_ -> assertThat(hinweise(vorgang)).containsExactly(ABGELEHNT_A07));
  }

  @Test
  void gleichzeitigeHinweiseBekommenFortlaufendeNummern(Scenario scenario) {
    var vorgang = UUID.randomUUID();
    scenario
        .publish(ablehnungMit(abgelehnt(vorgang)))
        .andWaitForStateChange(() -> klaerfaelle(vorgang), zeilen -> !zeilen.isEmpty())
        .andVerify(_ -> {});

    scenario
        .stimulate(
            inTransaktion((transaktion, ereignisse) ->
                transaktion.executeWithoutResult(status -> {
                  for (int i = 0; i < 10; i++) {
                    ereignisse.publishEvent(
                        new VorgangWiedereroeffnet(
                            UUID.randomUUID(),
                            "9900000000011",
                            vorgang,
                            Vorgangsart.LIEFERENDE,
                            "12345678913",
                            JETZT));
                  }
                })))
        .andWaitForStateChange(() -> offenePublikationen(vorgang), anzahl -> anzahl == 0)
        .andVerify(_ ->
            assertThat(
                    jdbc.sql(
                            """
                            select e.nummer from klaerfall.klaerfall_eintrag e
                            join klaerfall.klaerfall k on k.id = e.klaerfall_id
                            where k.bezug_id = :vorgang order by e.nummer
                            """)
                        .param("vorgang", vorgang)
                        .query(Integer.class)
                        .list())
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));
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

  private static VorgangAbgeschlossen abgelehnt(UUID vorgang) {
    return new VorgangAbgeschlossen(
        UUID.randomUUID(),
        "9900000000011",
        vorgang,
        Vorgangsart.LIEFERBEGINN,
        "12345678913",
        Vorgangsergebnis.ABGELEHNT,
        Optional.of("A07"),
        JETZT);
  }

  private static VorgangInKlaerung ablehnungMit(VorgangAbgeschlossen abschluss) {
    return new VorgangInKlaerung(
        UUID.randomUUID(),
        "9900000000011",
        abschluss.vorgang(),
        de.dmnsoftware.mako.prozesse.api.Klaerungsgrund.ANMELDUNG_ABGELEHNT,
        de.dmnsoftware.mako.prozesse.api.Prioritaet.NORMAL,
        Optional.of("A07"),
        JETZT,
        Optional.of(abschluss),
        Optional.empty());
  }

  private List<String> hinweise(UUID vorgang) {
    return jdbc.sql(
            """
            select e.begruendung from klaerfall.klaerfall_eintrag e
            join klaerfall.klaerfall k on k.id = e.klaerfall_id
            where k.bezug_id = :vorgang and e.art = 'HINWEIS'
            """)
        .param("vorgang", vorgang)
        .query(String.class)
        .list();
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
