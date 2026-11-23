package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.application.Befunde;
import de.dmnsoftware.mako.messwerte.internal.application.Ersatzwerte;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungen;
import de.dmnsoftware.mako.messwerte.internal.application.Messwerte;
import de.dmnsoftware.mako.messwerte.internal.application.NeueLieferung;
import de.dmnsoftware.mako.messwerte.internal.application.NeueZeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.NeuerBefund;
import de.dmnsoftware.mako.messwerte.internal.application.Neuerposten;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzverfahren;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungskopf;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Befund;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
class MesswertPersistenzIT {

  private static final Testkennungen KENNUNGEN = new Testkennungen(5432);
  private static final String MANDANT = KENNUNGEN.codenummer().id();
  private static final String ABSENDER = KENNUNGEN.codenummer().id();
  private static final String MALO = KENNUNGEN.malo().id();
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private final Importposten importposten;
  private final Zeitreihen zeitreihen;
  private final Lieferungen lieferungen;
  private final Messwerte messwerte;
  private final Befunde befunde;
  private final Ersatzwerte ersatzwerte;
  private final Partitionspflege partitionspflege;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final DataSource quelle;

  @Autowired
  MesswertPersistenzIT(
      Importposten importposten,
      Zeitreihen zeitreihen,
      Lieferungen lieferungen,
      Messwerte messwerte,
      Befunde befunde,
      Ersatzwerte ersatzwerte,
      Partitionspflege partitionspflege,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      DataSource quelle) {
    this.importposten = importposten;
    this.zeitreihen = zeitreihen;
    this.lieferungen = lieferungen;
    this.messwerte = messwerte;
    this.befunde = befunde;
    this.ersatzwerte = ersatzwerte;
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
  void statuscodesDesEnumsPassenZumCheckDerTabelle() {
    var zeitreihe = zeitreihe(Messwertart.LASTGANG, "1-1:1.29.0");
    var lieferung = lieferung("D1");
    var werte =
        Arrays.stream(Messwertstatus.values())
            .map(status ->
                new Viertelstundenwert(
                    TAG.plusSeconds(900L * status.code()), status, BigDecimal.ONE, List.of()))
            .toList();

    messwerte.anhaengen(zeitreihe, lieferung, JETZT, werte);

    assertThat(messwerte.aktuelle(zeitreihe.id(), new Zeitraum(TAG, TAG.plusSeconds(3600 * 2))))
        .extracting(Viertelstundenwert::status)
        .containsExactly(Messwertstatus.values());
    assertThatThrownBy(() ->
            jdbc.sql(
                    """
                    insert into messwerte.messwert
                      (zeitreihe_id, beginn, version, lieferung_id, status, wert, mandant_id)
                    values (:zeitreihe, :beginn, :version, :lieferung, 5, 1, :mandant)
                    """)
                .param("zeitreihe", zeitreihe.id())
                .param("beginn", Timestamp.from(TAG))
                .param("version", Timestamp.from(JETZT))
                .param("lieferung", lieferung)
                .param("mandant", MANDANT)
                .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void messwertBehaeltDieSkala() {
    var zeitreihe = zeitreihe(Messwertart.LASTGANG, "1-1:1.29.0");
    var werte =
        List.of(
            new Viertelstundenwert(
                TAG, Messwertstatus.WAHR, new BigDecimal("0.0001000"), List.of()),
            new Viertelstundenwert(
                TAG.plusSeconds(900),
                Messwertstatus.WAHR,
                new BigDecimal("-12345678.5"),
                List.of()));

    messwerte.anhaengen(zeitreihe, lieferung("D1"), JETZT, werte);

    assertThat(messwerte.aktuelle(zeitreihe.id(), new Zeitraum(TAG, TAG.plusSeconds(1800))))
        .extracting(Viertelstundenwert::wert)
        .containsExactly(new BigDecimal("0.0001000"), new BigDecimal("-12345678.5"));
  }

  @Test
  void viertelstundenrasterIstImCheckUnabhaengigVonDerZeitzone() {
    var zeitreihe = zeitreihe(Messwertart.LASTGANG, "1-1:1.29.0");
    var schief =
        List.of(
            new Viertelstundenwert(
                TAG.plusSeconds(60), Messwertstatus.WAHR, BigDecimal.ONE, List.of()));

    assertThatThrownBy(() ->
            transaktion.executeWithoutResult(status -> {
              jdbc.sql("set local time zone 'Asia/Kolkata'").update();
              messwerte.anhaengen(zeitreihe, lieferung("D1"), JETZT, schief);
            }))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void konflikteWerdenOhneAusnahmeEntschieden() {
    var nachricht = UUID.randomUUID();
    var posten =
        new Neuerposten(MANDANT, nachricht, UUID.randomUUID(), "13025", Optional.empty(), JETZT);
    assertThat(importposten.anlegen(posten)).isTrue();
    assertThat(importposten.anlegen(posten)).isFalse();

    var zeitreihe = zeitreihe(Messwertart.ZAEHLERSTAND, "1-1:1.8.1");
    assertThat(zeitreihe(Messwertart.ZAEHLERSTAND, "1-1:1.8.1").id()).isEqualTo(zeitreihe.id());

    var lieferung = lieferung("D7");
    assertThat(lieferungen.anlegen(neueLieferung("D7", "IMPORTIERT", Optional.empty()))).isEmpty();
    assertThat(
            lieferungen.anlegen(
                neueLieferung("D7", "ABGEWIESEN", Optional.of(Abweisungsgrund.UNVERWERTBAR))))
        .isPresent();

    var stand =
        new Zaehlerstand(
            TAG,
            Messwertstatus.WAHR,
            new BigDecimal("4711"),
            Optional.empty(),
            Optional.empty(),
            List.of());
    assertThat(messwerte.zaehlerstandAnlegen(zeitreihe, lieferung, stand)).isTrue();
    assertThat(messwerte.zaehlerstandAnlegen(zeitreihe, lieferung, stand)).isFalse();
    assertThat(messwerte.zaehlerstandAnlegen(zeitreihe, lieferung("D8"), stand)).isFalse();
    messwerte.stornieren(lieferung);
    assertThat(messwerte.zaehlerstandAnlegen(zeitreihe, lieferung("D9"), stand)).isTrue();
    assertThat(messwerte.gueltigerStand(zeitreihe.id(), TAG)).isPresent();

    var mengenreihe = zeitreihe(Messwertart.ENERGIEMENGE, "1-1:1.8.0");
    var menge =
        new Energiemenge(
            TAG, TAG.plusSeconds(86_400), Messwertstatus.WAHR, BigDecimal.TEN, List.of());
    assertThat(messwerte.energiemengeAnlegen(mengenreihe, lieferung, menge)).isTrue();
    assertThat(messwerte.energiemengeAnlegen(mengenreihe, lieferung("D10"), menge)).isFalse();

    var lastgang = zeitreihe(Messwertart.LASTGANG, "1-1:1.29.0");
    var befund =
        new Befund(
            Plausibilitaetsregel.LUECKE,
            TAG,
            TAG.plusSeconds(1800),
            2,
            Map.of(),
            List.of(lieferung));
    var erster = befunde.eroeffnen(new NeuerBefund(lastgang, Optional.empty(), befund, JETZT));
    assertThat(erster).isPresent();
    assertThat(befunde.eroeffnen(new NeuerBefund(lastgang, Optional.empty(), befund, JETZT)))
        .isEmpty();
    assertThat(befunde.offen(lastgang.id(), Set.of(Plausibilitaetsregel.LUECKE)))
        .singleElement()
        .satisfies(offen -> {
          assertThat(offen.lieferungen()).containsExactly(lieferung);
          assertThat(offen.anzahl()).isEqualTo(2);
        });
    befunde.schliessen(List.of(erster.get()), JETZT);
    assertThat(befunde.eroeffnen(new NeuerBefund(lastgang, Optional.empty(), befund, JETZT)))
        .isPresent();

    var ersatz =
        List.of(new Ersatzwert(TAG, new BigDecimal("1.25"), Ersatzverfahren.INTERPOLATION));
    assertThat(ersatzwerte.anlegen(lastgang, erster.get(), ersatz, JETZT)).isOne();
    assertThat(ersatzwerte.anlegen(lastgang, erster.get(), ersatz, JETZT)).isZero();
  }

  @Test
  void abfragenNutzenIhreIndizes() {
    var plaene =
        transaktion.execute(status -> {
          jdbc.sql("set local enable_seqscan = off").update();
          return List.of(
              plan(
                  """
                  select distinct on (beginn) beginn, status, wert from messwerte.messwert
                  where zeitreihe_id = 1 and beginn >= '2026-11-21T23:00:00Z'
                    and beginn < '2026-11-22T23:00:00Z'
                  order by beginn, version desc
                  """),
              plan(
                  """
                  select lz.lieferung_id from messwerte.lieferung_zeitreihe lz
                  where lz.zeitreihe_id = 1 and lz.ende > now() and lz.beginn < now()
                  """),
              plan(
                  """
                  select wert from messwerte.zaehlerstand
                  where zeitreihe_id = 1 and zeitpunkt < now() and not storniert
                  order by zeitpunkt desc limit 2
                  """),
              plan(
                  """
                  select id from messwerte.importposten
                  where status = 'OFFEN' and faellig_um <= now()
                  order by faellig_um, id limit 50 for update skip locked
                  """));
        });

    assertThat(plaene.get(0)).contains("messwert_2026_11_pkey").doesNotContain("messwert_2026_10");
    assertThat(plaene.get(1)).contains("lieferung_zeitreihe_ende");
    assertThat(plaene.get(2)).contains("zaehlerstand_gueltig");
    assertThat(plaene.get(3)).contains("importposten_faellig");
  }

  private String plan(String sql) {
    return String.join("\n", jdbc.sql("explain " + sql).query(String.class).list());
  }

  private Zeitreihe zeitreihe(Messwertart art, String obis) {
    return zeitreihen
        .anlegen(
            List.of(
                new NeueZeitreihe(new Zeitreihenschluessel(MANDANT, art, MALO, obis, ""), "KWH")),
            JETZT)
        .getFirst();
  }

  private long lieferung(String dokumentennummer) {
    return lieferungen
        .anlegen(neueLieferung(dokumentennummer, "IMPORTIERT", Optional.empty()))
        .orElseThrow();
  }

  private static NeueLieferung neueLieferung(
      String dokumentennummer, String status, Optional<Abweisungsgrund> grund) {
    return new NeueLieferung(
        new Lieferungskopf(
            MANDANT,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "13025",
            ABSENDER,
            dokumentennummer,
            JETZT),
        Optional.of(MALO),
        "LASTGANG",
        status,
        grund,
        "a".repeat(64),
        JETZT);
  }
}
