package de.dmnsoftware.mako.prozesse;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.WIR;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.geprueft;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.mitternacht;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class ProzesseModulIT {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }

  private final LieferbeginnAnlegen anlegen;
  private final Marktlokationen marktlokationen;
  private final Belieferungen belieferungen;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;

  @Autowired
  ProzesseModulIT(
      LieferbeginnAnlegen anlegen,
      Marktlokationen marktlokationen,
      Belieferungen belieferungen,
      JdbcClient jdbc,
      TransactionTemplate transaktion) {
    this.anlegen = anlegen;
    this.marktlokationen = marktlokationen;
    this.belieferungen = belieferungen;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
  }

  @Test
  void bestaetigungSchliesstDenLieferbeginnAb(Scenario scenario) {
    var malo = neueMalo();
    var vorgang = Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(malo, BEGINN)));

    scenario
        .publish(bestaetigung(malo, vorgang))
        .andWaitForEventOfType(VorgangAbgeschlossen.class)
        .matching(abgeschlossen -> abgeschlossen.vorgang().equals(vorgang))
        .toArriveAndVerify(abgeschlossen -> {
          assertThat(abgeschlossen.ergebnis()).isEqualTo(Vorgangsergebnis.ZUGEORDNET);
          assertThat(abgeschlossen.mandant()).isEqualTo(MANDANT);
          assertThat(status(vorgang)).isEqualTo("ZUGEORDNET");
          assertThat(
                  jdbc.sql(
                          "select count(*) from prozesse.belieferung b join prozesse.marktlokation m"
                              + " on m.id = b.marktlokation_id where m.malo_id = :malo and b.beginn = :beginn")
                      .param("malo", malo.id())
                      .param("beginn", BEGINN)
                      .query(Long.class)
                      .single())
              .isEqualTo(1);
        });
  }

  @Test
  void beendigungsanfrageStartetLieferendeUndBeauftragtDieAntwort(Scenario scenario) {
    var malo = belieferteMalo();

    scenario
        .publish(anfrage(malo, "NB-A1"))
        .andWaitForEventOfType(UtilmdZumVersand.class)
        .matching(
            auftrag -> auftrag.utilmd().vorgaenge().getFirst().marktlokationen().contains(malo))
        .toArriveAndVerify(auftrag -> {
          var antwort = auftrag.utilmd().vorgaenge().getFirst();
          assertThat(auftrag.mandant()).isEqualTo(MANDANT);
          assertThat(antwort.pruefidentifikator().alsText()).isEqualTo("55011");
          assertThat(antwort.bezugsvorgang()).contains("NB-A1");
          assertThat(
                  jdbc.sql(
                          "select r.art from prozesse.vorgang_referenz r join prozesse.vorgang v"
                              + " on v.id = r.vorgang_id where v.vorgangsnummer = :nummer")
                      .param("nummer", antwort.vorgangsnummer())
                      .query(String.class)
                      .list())
              .containsExactlyInAnyOrder(
                  "VORGANGSNUMMER_EIGEN",
                  "VORGANGSNUMMER_PARTNER",
                  "DOKUMENTNUMMER",
                  "VERSANDAUFTRAG");
        });
  }

  @Test
  void versendeteAnmeldungIstGesendet(Scenario scenario) {
    var vorgang =
        Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(neueMalo(), BEGINN)));

    scenario
        .publish(
            new NachrichtVersendet(
                auftrag(vorgang), MANDANT, UUID.randomUUID(), "MK1", "UTILMD_1.txt", JETZT))
        .andWaitForStateChange(() -> status(vorgang), "GESENDET"::equals)
        .andVerify(stand -> assertThat(stand).isEqualTo("GESENDET"));
  }

  @Test
  void zurueckgewieseneContrlSchliesstDieAnmeldungAb(Scenario scenario) {
    var vorgang =
        Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(neueMalo(), BEGINN)));

    scenario
        .publish(
            new ContrlEmpfangen(
                UUID.randomUUID(),
                MANDANT,
                auftrag(vorgang),
                "MK1",
                Contrl.Aktion.ZURUECKGEWIESEN,
                JETZT))
        .andWaitForEventOfType(VorgangAbgeschlossen.class)
        .matching(abgeschlossen -> abgeschlossen.vorgang().equals(vorgang))
        .toArriveAndVerify(abgeschlossen -> {
          assertThat(abgeschlossen.ergebnis()).isEqualTo(Vorgangsergebnis.ABGEWIESEN);
          assertThat(status(vorgang)).isEqualTo("ABGEWIESEN");
        });
  }

  @Test
  void dasselbeEreignisZweimalErgibtEinenVorgang(Scenario scenario) {
    var malo = belieferteMalo();
    var anfrage = anfrage(malo, "NB-A2");

    scenario
        .publish(anfrage)
        .andWaitForEventOfType(VorgangGestartet.class)
        .matching(gestartet -> gestartet.malo().equals(malo.id()))
        .toArrive();
    scenario
        .publish(anfrage)
        .andWaitForStateChange(() -> offen(anfrage.nachricht()) ? null : Boolean.TRUE)
        .andVerify(_ -> {
          assertThat(vorgaengeFuer(malo)).isEqualTo(1);
          assertThat(
                  jdbc.sql(
                          "select count(*) from prozesse.vorgang_referenz r"
                              + " join prozesse.vorgang v on v.id = r.vorgang_id"
                              + " join prozesse.marktlokation m on m.id = v.marktlokation_id"
                              + " where m.malo_id = :malo and r.art = 'VERSANDAUFTRAG'")
                      .param("malo", malo.id())
                      .query(Long.class)
                      .single())
              .isEqualTo(1);
        });
  }

  @Test
  void fehlschlagenderAnwendungsfallLaesstDiePublikationOffen(Scenario scenario) {
    var geprueft =
        new NachrichtGeprueft(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            MANDANT,
            "UTILMD",
            LocalDate.of(2026, 10, 1),
            JETZT,
            List.of(new VerarbeitbarerGeschaeftsvorfall(1, Optional.of("X"), "55002")));

    scenario
        .publish(geprueft)
        .andWaitForStateChange(() -> offen(geprueft.nachricht()) ? Boolean.TRUE : null)
        .andVerify(offen -> assertThat(offen).isTrue());
  }

  private MaloId belieferteMalo() {
    var malo = neueMalo();
    Mandantenkontext.mit(
        MANDANT,
        () ->
            transaktion.executeWithoutResult(_ -> {
              var marktlokation = marktlokationen.anlegen(malo.id(), NETZ.id());
              belieferungen.anlegen(
                  marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());
            }));
    return malo;
  }

  private NachrichtGeprueft bestaetigung(MaloId malo, UUID vorgang) {
    var nummer =
        jdbc.sql("select vorgangsnummer from prozesse.vorgang where id = :id")
            .param("id", vorgang)
            .query(String.class)
            .single();
    return geprueft(
        MANDANT,
        new Partnernachrichten(JETZT)
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-B1"),
                nummer,
                malo,
                mitternacht(BEGINN),
                Partnernachrichten.Anlass.WECHSEL),
        NETZ,
        "NB-B1",
        "55002",
        JETZT);
  }

  private NachrichtGeprueft anfrage(MaloId malo, String vorgangsnummer) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(JETZT)
            .beendigungsanfrage(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, vorgangsnummer),
                malo,
                mitternacht(BEGINN),
                LocalDate.of(2026, 11, 23),
                Partnernachrichten.Anlass.WECHSEL,
                Testnachrichten.KUNDE,
                new Testkennungen(3).codenummer()),
        NETZ,
        vorgangsnummer,
        "55010",
        JETZT);
  }

  private UUID auftrag(UUID vorgang) {
    return UUID.fromString(
        jdbc.sql(
                "select wert from prozesse.vorgang_referenz where vorgang_id = :vorgang"
                    + " and art = 'VERSANDAUFTRAG'")
            .param("vorgang", vorgang)
            .query(String.class)
            .single());
  }

  private String status(UUID vorgang) {
    return jdbc.sql("select status from prozesse.vorgang where id = :id")
        .param("id", vorgang)
        .query(String.class)
        .single();
  }

  private long vorgaengeFuer(MaloId malo) {
    return jdbc.sql(
            "select count(*) from prozesse.vorgang v join prozesse.marktlokation m"
                + " on m.id = v.marktlokation_id where m.malo_id = :malo")
        .param("malo", malo.id())
        .query(Long.class)
        .single();
  }

  private boolean offen(UUID nachricht) {
    return jdbc.sql(
                "select count(*) from ereignisse.event_publication where completion_date is null"
                    + " and serialized_event like :inhalt")
            .param("inhalt", "%" + nachricht + "%")
            .query(Long.class)
            .single()
        > 0;
  }
}
