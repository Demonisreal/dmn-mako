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
import de.dmnsoftware.kalender.Feiertag;
import de.dmnsoftware.kalender.Kalenderjahr;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.Fristenlauf;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.wechsel.VerstellbareUhr;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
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
@Import({Prozessattrappen.class, JahresendeIT.OhneFolgejahr.class})
class JahresendeIT {

  private static final Instant DREISSIGSTER = Instant.parse("2027-12-30T12:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2028, 1, 17);
  private static final VerstellbareUhr UHR = new VerstellbareUhr(DREISSIGSTER);

  record Frist(String status, Instant faelligUm, Integer fehlendesJahr) {}

  @TestConfiguration(proxyBeanMethods = false)
  static class OhneFolgejahr {

    @Bean
    @Primary
    Clock dreissigsterDezember() {
      return UHR;
    }

    @Bean
    @Primary
    Werktagskalender nur2027() {
      return new Werktagskalender(
          List.of(
              new Kalenderjahr(
                  Year.of(2027),
                  List.of(
                      new Feiertag(LocalDate.of(2027, 1, 1), "Neujahr"),
                      new Feiertag(LocalDate.of(2027, 12, 24), "Heiligabend"),
                      new Feiertag(LocalDate.of(2027, 12, 25), "1. Weihnachtstag"),
                      new Feiertag(LocalDate.of(2027, 12, 26), "2. Weihnachtstag"),
                      new Feiertag(LocalDate.of(2027, 12, 31), "Silvester")))));
    }
  }

  private final LieferbeginnAnlegen anlegen;
  private final Marktlokationen marktlokationen;
  private final Belieferungen belieferungen;
  private final Fristenlauf fristenlauf;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;

  @Autowired
  JahresendeIT(
      LieferbeginnAnlegen anlegen,
      Marktlokationen marktlokationen,
      Belieferungen belieferungen,
      Fristenlauf fristenlauf,
      JdbcClient jdbc,
      TransactionTemplate transaktion) {
    this.anlegen = anlegen;
    this.marktlokationen = marktlokationen;
    this.belieferungen = belieferungen;
    this.fristenlauf = fristenlauf;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
  }

  @BeforeEach
  void uhrZuruecksetzen() {
    UHR.stellen(DREISSIGSTER);
  }

  @Test
  void anmeldungAmJahresendeSpeichertEineNichtBerechenbareAntwortfrist(Scenario scenario) {
    var vorgang = gesendet(scenario, neueMalo());

    assertThat(frist(vorgang, "ANTWORT_NB")).isEqualTo(new Frist("NICHT_BERECHENBAR", null, 2028));
    UHR.stellen(Instant.parse("2028-02-01T12:00:00Z"));
    fristenlauf.durchlaufen();
    assertThat(frist(vorgang, "ANTWORT_NB")).isEqualTo(new Frist("NICHT_BERECHENBAR", null, 2028));
  }

  @Test
  void bestaetigungErledigtDieNichtBerechenbareAntwortfrist(Scenario scenario) {
    var malo = neueMalo();
    var vorgang = gesendet(scenario, malo);

    scenario
        .publish(bestaetigung(malo, vorgang))
        .andWaitForStateChange(() -> status(vorgang), "ZUGEORDNET"::equals)
        .andVerify(_ ->
            assertThat(frist(vorgang, "ANTWORT_NB")).isEqualTo(new Frist("ERLEDIGT", null, 2028)));
  }

  @Test
  void lieferendeAmJahresendeKommtBisZurAngekuendigtenBeendigung(Scenario scenario) {
    var malo = belieferteMalo();

    scenario
        .publish(anfrage(malo))
        .andWaitForStateChange(() -> lieferende(malo))
        .andVerify(vorgang -> {
          assertThat(status(vorgang)).isEqualTo("ANTWORT_OFFEN");
          assertThat(fristen(vorgang))
              .containsEntry("ANTWORT_LFA", new Frist("NICHT_BERECHENBAR", null, 2028))
              .containsEntry("BEENDIGUNG", new Frist("NICHT_BERECHENBAR", null, 2028));
        });
    var vorgang = lieferende(malo);
    scenario
        .publish(versendet(vorgang))
        .andWaitForStateChange(() -> status(vorgang), "ZUGESTIMMT"::equals)
        .andVerify(_ ->
            assertThat(fristen(vorgang))
                .containsEntry("ANTWORT_LFA", new Frist("ERLEDIGT", null, 2028)));
    scenario
        .publish(beendigung(malo))
        .andWaitForStateChange(() -> status(vorgang), "ENDE_ANGEKUENDIGT"::equals)
        .andVerify(_ ->
            assertThat(fristen(vorgang))
                .containsEntry("BEENDIGUNG", new Frist("ERLEDIGT", null, 2028)));
  }

  private UUID gesendet(Scenario scenario, MaloId malo) {
    var vorgang = Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(malo, BEGINN)));
    scenario
        .publish(versendet(vorgang))
        .andWaitForStateChange(() -> status(vorgang), "GESENDET"::equals)
        .andVerify(stand -> assertThat(stand).isEqualTo("GESENDET"));
    return vorgang;
  }

  private NachrichtVersendet versendet(UUID vorgang) {
    var auftrag =
        jdbc.sql(
                "select wert from prozesse.vorgang_referenz where vorgang_id = :vorgang"
                    + " and art = 'VERSANDAUFTRAG'")
            .param("vorgang", vorgang)
            .query(String.class)
            .single();
    return new NachrichtVersendet(
        UUID.fromString(auftrag), MANDANT, UUID.randomUUID(), "MK1", "UTILMD_1.txt", UHR.instant());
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
        new Partnernachrichten(UHR.instant())
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-J1"),
                nummer,
                malo,
                mitternacht(BEGINN),
                Partnernachrichten.Anlass.WECHSEL),
        NETZ,
        "NB-J1",
        "55002",
        UHR.instant());
  }

  private NachrichtGeprueft anfrage(MaloId malo) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(UHR.instant())
            .beendigungsanfrage(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-J2"),
                malo,
                mitternacht(BEGINN),
                LocalDate.of(2027, 12, 30),
                Partnernachrichten.Anlass.WECHSEL,
                Testnachrichten.KUNDE,
                new Testkennungen(3).codenummer()),
        NETZ,
        "NB-J2",
        "55010",
        UHR.instant());
  }

  private NachrichtGeprueft beendigung(MaloId malo) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(UHR.instant())
            .beendigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-J3"), malo, mitternacht(BEGINN)),
        NETZ,
        "NB-J3",
        "55037",
        UHR.instant());
  }

  private UUID lieferende(MaloId malo) {
    return jdbc.sql(
            "select v.id from prozesse.vorgang v join prozesse.marktlokation m"
                + " on m.id = v.marktlokation_id where m.malo_id = :malo and v.art = 'LIEFERENDE'")
        .param("malo", malo.id())
        .query(UUID.class)
        .optional()
        .orElse(null);
  }

  private String status(UUID vorgang) {
    return jdbc.sql("select status from prozesse.vorgang where id = :id")
        .param("id", vorgang)
        .query(String.class)
        .single();
  }

  private Frist frist(UUID vorgang, String art) {
    return fristen(vorgang).get(art);
  }

  private Map<String, Frist> fristen(UUID vorgang) {
    return jdbc
        .sql(
            "select art, status, faellig_um, fehlendes_jahr from prozesse.frist"
                + " where vorgang_id = :vorgang")
        .param("vorgang", vorgang)
        .query((zeile, _) -> {
          var faellig = zeile.getTimestamp("faellig_um");
          return Map.entry(
              zeile.getString("art"),
              new Frist(
                  zeile.getString("status"),
                  faellig == null ? null : faellig.toInstant(),
                  zeile.getObject("fehlendes_jahr", Integer.class)));
        })
        .list()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }
}
