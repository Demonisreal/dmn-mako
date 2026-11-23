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
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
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

  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);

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
    var auftraege = Prozessattrappen.AUFTRAEGE.size();

    scenario
        .publish(anfrage(malo, "NB-A1"))
        .andWaitForEventOfType(VorgangGestartet.class)
        .matching(gestartet -> gestartet.malo().equals(malo.id()))
        .toArriveAndVerify(gestartet -> {
          assertThat(gestartet.art()).isEqualTo(Vorgangsart.LIEFERENDE);
          assertThat(Prozessattrappen.AUFTRAEGE).hasSize(auftraege + 1);
          assertThat(
                  jdbc.sql(
                          "select count(*) from prozesse.vorgang_referenz where vorgang_id = :vorgang")
                      .param("vorgang", gestartet.vorgang())
                      .query(Long.class)
                      .single())
              .isEqualTo(3);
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
        .andVerify(_ -> assertThat(vorgaengeFuer(malo)).isEqualTo(1));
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
            Instant.now(),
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
        new Partnernachrichten(Instant.now())
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-B1"),
                nummer,
                malo,
                mitternacht(BEGINN),
                Partnernachrichten.Anlass.WECHSEL),
        NETZ,
        "NB-B1",
        "55002",
        Instant.now());
  }

  private NachrichtGeprueft anfrage(MaloId malo, String vorgangsnummer) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(Instant.now())
            .beendigungsanfrage(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, vorgangsnummer),
                malo,
                mitternacht(BEGINN),
                LocalDate.now(Prozessumgebung.BERLIN),
                Partnernachrichten.Anlass.WECHSEL,
                Testnachrichten.KUNDE,
                new Testkennungen(3).codenummer()),
        NETZ,
        vorgangsnummer,
        "55010",
        Instant.now());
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
