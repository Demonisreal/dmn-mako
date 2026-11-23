package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.ImportierteZeitreihe;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Einlieferung.Umgebung.class)
class MesswertimportIT {

  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant VORTAG = Instant.parse("2026-11-20T23:00:00Z");

  private final Einlieferung einlieferung;
  private final Partitionspflege partitionspflege;
  private final Testuhr uhr;
  private final JdbcClient jdbc;
  private final DataSource quelle;
  private final Testkennungen kennungen = new Testkennungen(13025);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten =
      new Messwertnachrichten(kennungen, Einlieferung.BEGINN);

  @Autowired
  MesswertimportIT(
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
  void lastgangMitZweiKennzahlenErgibtEineLieferungUndEinEreignis(PublishedEvents ereignisse) {
    var melo = kennungen.melo();
    var nachricht =
        einlieferung.einliefern(
            nachrichten.lastgangMesslokation(
                msb, lieferant, melo, TAG, werte("1.5", "2.250", "3"), werte("0", "0.5", "0")));

    assertThat(einlieferung.importieren()).isEqualTo(BatchStatus.COMPLETED);

    var importiert = ereignis(ereignisse, MesswerteImportiert.class);
    assertThat(importiert.nachricht()).isEqualTo(nachricht);
    assertThat(importiert.mandant()).isEqualTo(lieferant.id());
    assertThat(importiert.meldepunkt()).isEqualTo(melo.id());
    assertThat(importiert.art()).isEqualTo(Messwertart.LASTGANG);
    assertThat(importiert.korrektur()).isFalse();
    assertThat(importiert.zeitreihen())
        .extracting(ImportierteZeitreihe::obis, ImportierteZeitreihe::anzahl)
        .containsExactlyInAnyOrder(
            tuple(Messwertnachrichten.OBIS_BEZUG, 3),
            tuple(Messwertnachrichten.OBIS_EINSPEISUNG, 3));
    assertThat(posten(nachricht)).isEqualTo("ERLEDIGT");
    assertThat(zahl("select count(*) from messwerte.messwert")).isEqualTo(6);
    assertThat(zahl("select count(*) from messwerte.lieferung_zeitreihe")).isEqualTo(2);
    assertThat(
            jdbc.sql("select wert from messwerte.messwert where wert = 2.25")
                .query(BigDecimal.class)
                .single())
        .isEqualTo(new BigDecimal("2.250"));
  }

  @Test
  void zaehlerstaendeMitHochUndNiedertarifTragenGeraetUndAblesedatum(PublishedEvents ereignisse) {
    einlieferung.einliefern(zaehlerstaende(kennungen.melo(), TAG, "4711.0", "815.5"));

    einlieferung.importieren();

    var importiert = ereignis(ereignisse, MesswerteImportiert.class);
    assertThat(importiert.art()).isEqualTo(Messwertart.ZAEHLERSTAND);
    assertThat(importiert.zeitreihen())
        .allSatisfy(zeitreihe -> {
          assertThat(zeitreihe.geraet()).contains("1ESY1160123456");
          assertThat(zeitreihe.beginn()).isEqualTo(TAG).isEqualTo(zeitreihe.ende());
        });
    assertThat(
            jdbc.sql("select distinct ablesedatum from messwerte.zaehlerstand")
                .query(LocalDate.class)
                .single())
        .isEqualTo(LocalDate.of(2026, 11, 21));
  }

  @Test
  void energiemengeWirdImportiert(PublishedEvents ereignisse) {
    einlieferung.einliefern(
        nachrichten.energiemenge(
            msb,
            lieferant,
            kennungen.malo(),
            "K-4711",
            Instant.parse("2026-10-31T23:00:00Z"),
            Instant.parse("2026-11-30T23:00:00Z"),
            new BigDecimal("312.4")));

    einlieferung.importieren();

    assertThat(ereignis(ereignisse, MesswerteImportiert.class).art())
        .isEqualTo(Messwertart.ENERGIEMENGE);
    assertThat(zahl("select count(*) from messwerte.energiemenge")).isOne();
  }

  @Test
  void dieselbeNachrichtAusEinerNeuenDateiIstDublette(PublishedEvents ereignisse) {
    var lastgang = lastgang(kennungen.malo(), "1", "2");
    var erste = einlieferung.einliefern(lastgang);
    einlieferung.importieren();
    var zweite = einlieferung.einliefern(lastgang);

    einlieferung.importieren();

    assertThat(posten(erste)).isEqualTo("ERLEDIGT");
    assertThat(posten(zweite)).isEqualTo("DUBLETTE");
    assertThat(ereignisse.ofType(MesswerteImportiert.class)).hasSize(1);
    assertThat(zahl("select count(*) from messwerte.lieferung")).isOne();
  }

  @Test
  void dokumentnummerMitAnderemInhaltWirdAbgewiesen(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    var original = lastgang(malo, "1", "2");
    var erste = einlieferung.einliefern(original);
    var zweite = einlieferung.einliefern(mitDokumentennummer(lastgang(malo, "1", "3"), original));

    einlieferung.importieren();

    assertThat(posten(zweite)).isEqualTo("ABGEWIESEN DOKUMENTNUMMER_DOPPELT");
    var abgewiesen = ereignis(ereignisse, MesswertlieferungAbgewiesen.class);
    assertThat(abgewiesen.nachricht()).isEqualTo(zweite);
    assertThat(abgewiesen.bezugsnachricht()).contains(erste);
  }

  @Test
  void hoehereVersionIstKorrekturUndWirdAktuell(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, "1", "2"));
    einlieferung.importieren();
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    einlieferung.einliefern(
        spaeter.lastgangMarktlokation(msb, lieferant, malo, TAG, werte("1", "5")));

    einlieferung.importieren();

    assertThat(ereignisse.ofType(MesswerteImportiert.class))
        .extracting(MesswerteImportiert::korrektur)
        .containsExactly(false, true);
    assertThat(aktuelleWerte()).containsExactly(new BigDecimal("1"), new BigDecimal("5"));
    assertThat(offeneBefunde()).containsExactly(Plausibilitaetsregel.KORREKTURGRUND_FEHLT.name());
  }

  @Test
  void originalUndKorrekturImSelbenChunk(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    einlieferung.einliefern(lastgang(malo, "1", "2"));
    einlieferung.einliefern(
        spaeter.lastgangMarktlokation(
            msb,
            lieferant,
            malo,
            List.of(
                spaeter.korrigiert(TAG, new BigDecimal("1.5"), "Z81"),
                spaeter.korrigiert(TAG.plusSeconds(900), new BigDecimal("2.5"), "Z81"))));

    einlieferung.importieren();

    assertThat(ereignisse.ofType(MesswerteImportiert.class))
        .extracting(MesswerteImportiert::korrektur)
        .containsExactly(false, true);
    assertThat(aktuelleWerte()).containsExactly(new BigDecimal("1.5"), new BigDecimal("2.5"));
    assertThat(zahl("select count(*) from messwerte.messwert")).isEqualTo(4);
    assertThat(zahl("select count(*) from messwerte.zusatzangabe")).isEqualTo(2);
    assertThat(offeneBefunde()).isEmpty();
  }

  @Test
  void vorlaeufigNachWahrWirdAbgewiesen(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    var erste = einlieferung.einliefern(lastgang(malo, "1", "2"));
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    var zweite =
        einlieferung.einliefern(
            spaeter.lastgangMarktlokation(
                msb, lieferant, malo, List.of(spaeter.vorlaeufig(TAG, BigDecimal.ONE))));

    einlieferung.importieren();

    assertThat(posten(zweite)).isEqualTo("ABGEWIESEN STATUSWECHSEL_UNZULAESSIG");
    assertThat(lieferungsstatus(zweite)).isEqualTo("ABGEWIESEN STATUSWECHSEL_UNZULAESSIG");
    assertThat(ereignis(ereignisse, MesswertlieferungAbgewiesen.class).bezugsnachricht())
        .contains(erste);
  }

  @Test
  void gleicheVersionMitAnderemInhaltWidersprichtSich(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    var erste = einlieferung.einliefern(lastgang(malo, "1", "2"));
    var zweite = einlieferung.einliefern(lastgang(malo, "1", "4"));

    einlieferung.importieren();

    assertThat(posten(zweite)).isEqualTo("ABGEWIESEN VERSION_WIDERSPRUECHLICH");
    assertThat(ereignis(ereignisse, MesswertlieferungAbgewiesen.class).bezugsnachricht())
        .contains(erste);
  }

  @Test
  void verspaeteteVersionWirdVerlaufUndNichtAktuell(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    einlieferung.einliefern(
        spaeter.lastgangMarktlokation(msb, lieferant, malo, TAG, werte("3", "4")));
    einlieferung.importieren();
    einlieferung.einliefern(lastgang(malo, "1", "2"));

    einlieferung.importieren();

    assertThat(ereignisse.ofType(MesswerteImportiert.class))
        .extracting(importiert -> importiert.zeitreihen().getFirst().aktuell())
        .containsExactly(true, false);
    assertThat(aktuelleWerte()).containsExactly(new BigDecimal("3"), new BigDecimal("4"));
    assertThat(zahl("select count(*) from messwerte.messwert")).isEqualTo(4);
  }

  @Test
  void stornoNachDemOriginalImSelbenChunk(PublishedEvents ereignisse) {
    var original = zaehlerstaende(kennungen.melo(), TAG, "1000", "500");
    var erste = einlieferung.einliefern(original);
    var storno = einlieferung.einliefern(nachrichten.storno(original));

    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("ERLEDIGT");
    assertThat(lieferungsstatus(erste)).isEqualTo("STORNIERT ");
    assertThat(zahl("select count(*) from messwerte.zaehlerstand where storniert")).isEqualTo(2);
    assertThat(ereignisse.ofType(MesswerteImportiert.class)).hasSize(1);
  }

  @Test
  void stornoVorDemOriginalWartetAufDasOriginal() {
    var original = zaehlerstaende(kennungen.melo(), TAG, "1000", "500");
    var storno = einlieferung.einliefern(nachrichten.storno(original));
    var erste = einlieferung.einliefern(original);

    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("OFFEN");
    assertThat(lieferungsstatus(erste)).isEqualTo("IMPORTIERT ");

    uhr.vorstellen(Duration.ofMinutes(10));
    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("ERLEDIGT");
    assertThat(lieferungsstatus(erste)).isEqualTo("STORNIERT ");
  }

  @Test
  void stornoOhneBezugWirdNachDerWartezeitAbgewiesen(PublishedEvents ereignisse) {
    var storno =
        einlieferung.einliefern(
            nachrichten.storno(zaehlerstaende(kennungen.melo(), TAG, "1000", "500")));

    einlieferung.importieren();
    uhr.vorstellen(Duration.ofMinutes(30));
    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("OFFEN");

    uhr.vorstellen(Duration.ofMinutes(31));
    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("ABGEWIESEN STORNO_OHNE_BEZUG");
    assertThat(ereignis(ereignisse, MesswertlieferungAbgewiesen.class).grund())
        .isEqualTo(Abweisungsgrund.STORNO_OHNE_BEZUG);
  }

  @Test
  void stornoEinesLastgangsWirdAbgewiesen() {
    var original = lastgang(kennungen.malo(), "1", "2");
    einlieferung.einliefern(original);
    var storno = einlieferung.einliefern(nachrichten.storno(original));

    einlieferung.importieren();

    assertThat(posten(storno)).isEqualTo("ABGEWIESEN STORNO_FUER_LASTGANG");
  }

  @Test
  void zweiterStandOhneStornoWirdAbgewiesenGleicherIstDublette() {
    var melo = kennungen.melo();
    einlieferung.einliefern(zaehlerstaende(melo, TAG, "1000", "500"));
    var gleich = einlieferung.einliefern(zaehlerstaende(melo, TAG, "1000", "500"));
    var anders = einlieferung.einliefern(zaehlerstaende(melo, TAG, "1000", "501"));

    einlieferung.importieren();

    assertThat(posten(gleich)).isEqualTo("DUBLETTE");
    assertThat(posten(anders)).isEqualTo("ABGEWIESEN ZAEHLERSTAND_OHNE_STORNO");
  }

  @Test
  void ruecklaufWirdGemeldetUndMitDemStornoGeschlossen(PublishedEvents ereignisse) {
    var melo = kennungen.melo();
    einlieferung.einliefern(zaehlerstaende(melo, VORTAG, "1000", "500"));
    einlieferung.importieren();
    var rueckwaerts = zaehlerstaende(melo, TAG, "999", "501");
    einlieferung.einliefern(rueckwaerts);
    einlieferung.importieren();

    assertThat(offeneBefunde()).containsExactly(Plausibilitaetsregel.RUECKLAUF.name());

    einlieferung.einliefern(nachrichten.storno(rueckwaerts));
    einlieferung.importieren();

    assertThat(offeneBefunde()).isEmpty();
    assertThat(ereignisse.ofType(MesswertUnplausibel.class))
        .extracting(MesswertUnplausibel::regel, MesswertUnplausibel::geschlossen)
        .containsExactly(
            tuple(Plausibilitaetsregel.RUECKLAUF, false),
            tuple(Plausibilitaetsregel.RUECKLAUF, true));
  }

  @Test
  void negativerWertWirdGemeldetUndMitDerKorrekturGeschlossen(PublishedEvents ereignisse) {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, "1", "-2"));
    einlieferung.importieren();
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    einlieferung.einliefern(
        spaeter.lastgangMarktlokation(
            msb,
            lieferant,
            malo,
            List.of(
                spaeter.korrigiert(TAG, BigDecimal.ONE, "Z81"),
                spaeter.korrigiert(TAG.plusSeconds(900), BigDecimal.TWO, "Z81"))));

    einlieferung.importieren();

    assertThat(offeneBefunde()).isEmpty();
    assertThat(ereignisse.ofType(MesswertUnplausibel.class))
        .extracting(MesswertUnplausibel::regel, MesswertUnplausibel::geschlossen)
        .containsExactly(
            tuple(Plausibilitaetsregel.NEGATIV, false), tuple(Plausibilitaetsregel.NEGATIV, true));
  }

  @Test
  void einheitWeichtVonDerGespeichertenZeitreiheAb() {
    var malo = kennungen.malo();
    einlieferung.einliefern(lastgang(malo, "1", "2"));
    einlieferung.importieren();
    var spaeter = nachrichten.um(Einlieferung.BEGINN.plus(Duration.ofHours(1)));
    var blindarbeit =
        spaeter.lastgangMarktlokation(
            msb,
            lieferant,
            malo,
            List.of(
                new Mscons.Messwert(
                    Mscons.Messwertstatus.WAHRER_WERT,
                    BigDecimal.ONE,
                    Optional.of("K3"),
                    new Mscons.Messperiode(TAG, TAG.plusSeconds(900)))));
    var zweite = einlieferung.einliefern(blindarbeit);

    einlieferung.importieren();

    assertThat(posten(zweite)).isEqualTo("ABGEWIESEN EINHEIT_WIDERSPRICHT");
  }

  @Test
  void unverwertbareNachrichtStehtNurImPosten(PublishedEvents ereignisse) {
    var vorschlag =
        nachrichten.lastgangMarktlokation(
            msb,
            lieferant,
            kennungen.malo(),
            List.of(
                new Mscons.Messwert(
                    Mscons.Messwertstatus.VORSCHLAGSWERT,
                    BigDecimal.ONE,
                    Optional.empty(),
                    new Mscons.Messperiode(TAG, TAG.plusSeconds(900)))));
    var nachricht = einlieferung.einliefern(vorschlag);

    einlieferung.importieren();

    assertThat(posten(nachricht)).isEqualTo("ABGEWIESEN UNVERWERTBAR");
    assertThat(zahl("select count(*) from messwerte.lieferung")).isZero();
    assertThat(ereignis(ereignisse, MesswertlieferungAbgewiesen.class).grund())
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  @Disabled("Nachrichtenrohling bringt die Trennzeichen aus UNA noch nicht mit")
  void msconsMitDezimalkommaBrauchtDieTrennzeichenDesRohlings() {
    var nachricht =
        einlieferung.einliefern(
            lastgang(kennungen.malo(), "1.5", "2.25"), Trennzeichen.ausUna(":+,? '"));

    einlieferung.importieren();

    assertThat(posten(nachricht)).isEqualTo("ERLEDIGT");
    assertThat(aktuelleWerte()).containsExactly(new BigDecimal("1.5"), new BigDecimal("2.25"));
  }

  private Mscons lastgang(MaloId malo, String... werte) {
    return nachrichten.lastgangMarktlokation(msb, lieferant, malo, TAG, werte(werte));
  }

  private Mscons zaehlerstaende(MeloId melo, Instant zeitpunkt, String hoch, String nieder) {
    return nachrichten.zaehlerstaende(
        msb,
        lieferant,
        melo,
        "1ESY1160123456",
        zeitpunkt,
        LocalDate.of(2026, 11, 21),
        new BigDecimal(hoch),
        new BigDecimal(nieder));
  }

  private static Mscons mitDokumentennummer(Mscons mscons, Mscons vorbild) {
    return new Mscons(
        mscons.kopf(),
        mscons.dokumentenname(),
        vorbild.dokumentennummer(),
        mscons.nachrichtenfunktion(),
        mscons.nachrichtendatum(),
        mscons.pruefidentifikator(),
        mscons.absender(),
        mscons.empfaenger(),
        mscons.messreihen());
  }

  private static List<BigDecimal> werte(String... werte) {
    return Stream.of(werte).map(BigDecimal::new).toList();
  }

  private static <E> E ereignis(PublishedEvents ereignisse, Class<E> typ) {
    var gefunden = ereignisse.ofType(typ);
    assertThat(gefunden).as(typ.getSimpleName()).hasSize(1);
    return gefunden.iterator().next();
  }

  private String posten(UUID nachricht) {
    return jdbc.sql(
            """
            select trim(status || ' ' || coalesce(grund, ''))
            from messwerte.importposten where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }

  private String lieferungsstatus(UUID nachricht) {
    return jdbc.sql(
            """
            select status || ' ' || coalesce(grund, '')
            from messwerte.lieferung where nachricht_id = :nachricht
            """)
        .param("nachricht", nachricht)
        .query(String.class)
        .single();
  }

  private List<BigDecimal> aktuelleWerte() {
    return jdbc
        .sql(
            """
            select distinct on (beginn) wert from messwerte.messwert
            order by beginn, version desc
            """)
        .query(BigDecimal.class)
        .list()
        .stream()
        .map(BigDecimal::stripTrailingZeros)
        .toList();
  }

  private List<String> offeneBefunde() {
    return jdbc.sql("select regel from messwerte.befund where status = 'OFFEN' order by regel")
        .query(String.class)
        .list();
  }

  private int zahl(String sql) {
    return jdbc.sql(sql).query(Integer.class).single();
  }
}
