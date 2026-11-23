package de.dmnsoftware.mako.messwerte.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.messwerte.Testuhr;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.ImportierteZeitreihe;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsleser;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsteil;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Plausibilisierung;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Schwellen;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;

class LieferungsverarbeitungTest {

  static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  static final Importregeln REGELN =
      new Importregeln(
          Duration.ofHours(1), Period.ofMonths(36), Period.ofMonths(3), Duration.ofDays(40));
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant VORTAG = Instant.parse("2026-11-20T23:00:00Z");
  private static final Schwellen SCHWELLEN =
      new Schwellen(BigDecimal.TEN, BigDecimal.TWO, 8, new BigDecimal("5"), new BigDecimal("30"));

  private final Testlager lager = new Testlager();
  private final Testuhr uhr = new Testuhr(JETZT);
  private final Partitionspflege partitionspflege =
      new Partitionspflege(lager, new ResourcelessTransactionManager(), REGELN, uhr);
  private final Lieferungsverarbeitung verarbeitung =
      new Lieferungsverarbeitung(
          lager,
          lager,
          lager,
          lager,
          partitionspflege,
          new Plausibilisierung(SCHWELLEN),
          REGELN,
          uhr);
  private final Lieferungsleser leser = new Lieferungsleser();
  private final Testkennungen kennungen = new Testkennungen(11);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten = new Messwertnachrichten(kennungen, JETZT);
  private final Messwertnachrichten spaeter = nachrichten.um(JETZT.plus(Duration.ofHours(1)));
  private final List<UUID> nachrichtIds = new ArrayList<>();
  private final Map<UUID, Mscons> gelesen = new HashMap<>();

  @BeforeEach
  void partitionen() {
    lager.anlegen(LocalDate.of(2023, 11, 1), LocalDate.of(2027, 2, 1));
  }

  @Test
  void neuerLastgangWirdGeschriebenUndGemeldet() {
    var malo = kennungen.malo();

    var ereignisse = verarbeite(lastgang(malo, "1", "2"));

    var importiert = (MesswerteImportiert) ereignisse.getFirst();
    assertThat(ereignisse).hasSize(1);
    assertThat(importiert.mandant()).isEqualTo(lieferant.id());
    assertThat(importiert.nachricht()).isEqualTo(nachrichtIds.getFirst());
    assertThat(importiert.meldepunkt()).isEqualTo(malo.id());
    assertThat(importiert.art()).isEqualTo(Messwertart.LASTGANG);
    assertThat(importiert.version()).isEqualTo(JETZT);
    assertThat(importiert.korrektur()).isFalse();
    assertThat(importiert.importiertUm()).isEqualTo(JETZT);
    assertThat(importiert.zeitreihen())
        .containsExactly(
            new ImportierteZeitreihe(
                Messwertnachrichten.OBIS_BEZUG,
                Optional.empty(),
                TAG,
                TAG.plusSeconds(1800),
                2,
                true));
    assertThat(posten(0)).isEqualTo("ERLEDIGT 0");
    var lieferung = lager.lieferung(nachrichtIds.getFirst());
    assertThat(zeile(0).lieferung).isEqualTo(lieferung.id);
    assertThat(lieferung.status).isEqualTo("IMPORTIERT");
    assertThat(lieferung.neu.meldepunkt()).contains(malo.id());
    assertThat(lieferung.neu.art()).isEqualTo("LASTGANG");
    assertThat(lager.abschnitte)
        .singleElement()
        .satisfies(abschnitt -> {
          assertThat(abschnitt.lieferung()).isEqualTo(lieferung.id);
          assertThat(abschnitt.anzahl()).isEqualTo(2);
          assertThat(abschnitt.mandant()).isEqualTo(lieferant.id());
        });
    assertThat(lager.werte).hasSize(2);
  }

  @Test
  void zusatzangabenUndNegativeWerteWerdenGespeichertUndGemeldet() {
    var malo = kennungen.malo();
    var werte =
        List.of(
            nachrichten.ersatzwert(TAG, new BigDecimal("-1")),
            nachrichten.viertelstunde(TAG.plusSeconds(900), BigDecimal.ONE));

    var ereignisse = verarbeite(nachrichten.lastgangMarktlokation(msb, lieferant, malo, werte));

    assertThat(lager.zusatzangaben).hasSize(2);
    assertThat(ereignisse)
        .filteredOn(MesswertUnplausibel.class::isInstance)
        .map(MesswertUnplausibel.class::cast)
        .singleElement()
        .satisfies(befund -> {
          assertThat(befund.regel()).isEqualTo(Plausibilitaetsregel.NEGATIV);
          assertThat(befund.geschlossen()).isFalse();
          assertThat(befund.obis()).isEqualTo(Messwertnachrichten.OBIS_BEZUG);
          assertThat(befund.meldepunkt()).isEqualTo(malo.id());
          assertThat(befund.nachricht()).contains(nachrichtIds.getFirst());
          assertThat(befund.beginn()).isEqualTo(TAG);
          assertThat(befund.ende()).isEqualTo(TAG.plusSeconds(900));
          assertThat(befund.anzahl()).isOne();
          assertThat(befund.erkanntUm()).isEqualTo(JETZT);
          assertThat(befund.befund()).isEqualTo(lager.befunde.getFirst().id);
        });
    assertThat(lager.befunde.getFirst().neu.lieferung())
        .contains(lager.lieferung(nachrichtIds.getFirst()).id);
  }

  @Test
  void korrekturSchliesstAlteBefundeUndMeldetFehlendenKorrekturgrund() {
    var malo = kennungen.malo();
    verarbeite(lastgang(malo, "1", "-2"));

    var ereignisse =
        verarbeite(spaeter.lastgangMarktlokation(msb, lieferant, malo, TAG, werte("1", "3")));

    assertThat(ereignisse)
        .extracting(ereignis -> ereignis.getClass().getSimpleName())
        .containsExactly("MesswertUnplausibel", "MesswertUnplausibel", "MesswerteImportiert");
    assertThat(ereignisse.subList(0, 2))
        .map(MesswertUnplausibel.class::cast)
        .extracting(MesswertUnplausibel::regel, MesswertUnplausibel::geschlossen)
        .containsExactly(
            tuple(Plausibilitaetsregel.NEGATIV, true),
            tuple(Plausibilitaetsregel.KORREKTURGRUND_FEHLT, false));
    assertThat(((MesswerteImportiert) ereignisse.getLast()).korrektur()).isTrue();
    assertThat(lager.offeneBefunde())
        .singleElement()
        .satisfies(zeile -> assertThat(zeile.neu.befund().anzahl()).isEqualTo(2));
    assertThat(lager.befunde.getFirst().geschlossenUm).isEqualTo(JETZT);
  }

  @Test
  void verspaeteteVersionIstNichtAktuellUndMeldetUnzulaessigeFolge() {
    var malo = kennungen.malo();
    verarbeite(
        spaeter.lastgangMarktlokation(
            msb, lieferant, malo, List.of(spaeter.vorlaeufig(TAG, BigDecimal.ONE))));

    var ereignisse = verarbeite(lastgang(malo, "2"));

    assertThat(ereignisse.getFirst())
        .isInstanceOfSatisfying(
            MesswertUnplausibel.class,
            befund ->
                assertThat(befund.regel())
                    .isEqualTo(Plausibilitaetsregel.VERSION_NACHTRAEGLICH_UNZULAESSIG));
    var importiert = (MesswerteImportiert) ereignisse.getLast();
    assertThat(importiert.korrektur()).isFalse();
    assertThat(importiert.zeitreihen().getFirst().aktuell()).isFalse();
  }

  @Test
  void unzulaessigerWechselWirdMitBezugAbgewiesen() {
    var malo = kennungen.malo();
    verarbeite(lastgang(malo, "1"));

    var ereignisse =
        verarbeite(
            spaeter.lastgangMarktlokation(
                msb, lieferant, malo, List.of(spaeter.vorlaeufig(TAG, BigDecimal.ONE))));

    assertThat(ereignisse)
        .singleElement()
        .isEqualTo(abgewiesen(ereignisse, 1, Abweisungsgrund.STATUSWECHSEL_UNZULAESSIG, 0));
    assertThat(posten(1)).isEqualTo("ABGEWIESEN 0 STATUSWECHSEL_UNZULAESSIG");
    var lieferung = lager.lieferung(nachrichtIds.get(1));
    assertThat(lieferung.status).isEqualTo("ABGEWIESEN");
    assertThat(lieferung.neu.grund()).contains(Abweisungsgrund.STATUSWECHSEL_UNZULAESSIG);
    assertThat(lieferung.neu.meldepunkt()).contains(malo.id());
    assertThat(lieferung.neu.art()).isEqualTo("LASTGANG");
    assertThat(zeile(1).lieferung).isEqualTo(lieferung.id);
  }

  @Test
  void gleicheVersionMitAnderemWertWidersprichtSich() {
    var malo = kennungen.malo();
    verarbeite(lastgang(malo, "1"));

    var ereignisse = verarbeite(lastgang(malo, "2"));

    assertThat(ereignisse)
        .containsExactly(abgewiesen(ereignisse, 1, Abweisungsgrund.VERSION_WIDERSPRUECHLICH, 0));
  }

  @Test
  void gleicheVersionMitGleichemWertIstDublette() {
    var malo = kennungen.malo();
    verarbeite(lastgang(malo, "1"));

    assertThat(verarbeite(lastgang(malo, "1"))).isEmpty();
    assertThat(posten(1)).isEqualTo("DUBLETTE 0");
    assertThat(zeile(1).lieferung).isEqualTo(lager.lieferung(nachrichtIds.getFirst()).id);
  }

  @Test
  void dokumentnummerEntscheidetUeberDubletteOderAbweisung() {
    var malo = kennungen.malo();
    var original = lastgang(malo, "1");
    verarbeite(original);

    assertThat(verarbeite(original)).isEmpty();
    var ereignisse = verarbeite(mitDokumentennummer(lastgang(malo, "5"), original));

    assertThat(posten(1)).isEqualTo("DUBLETTE 0");
    assertThat(ereignisse)
        .containsExactly(abgewiesen(ereignisse, 2, Abweisungsgrund.DOKUMENTNUMMER_DOPPELT, 0));
  }

  @Test
  void andereEinheitAlsDieZeitreiheWirdAbgewiesen() {
    var malo = kennungen.malo();
    verarbeite(lastgang(malo, "1"));
    var blind =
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

    verarbeite(blind);

    assertThat(posten(1)).isEqualTo("ABGEWIESEN 0 EINHEIT_WIDERSPRICHT");
  }

  @Test
  void monatAusserhalbDesFenstersWirdAbgewiesenFehlendePartitionWartet() {
    var alt =
        nachrichten.lastgangMarktlokation(
            msb, lieferant, kennungen.malo(), Instant.parse("2023-10-15T22:00:00Z"), werte("1"));
    var kuenftig =
        nachrichten.lastgangMarktlokation(
            msb, lieferant, kennungen.malo(), Instant.parse("2027-02-27T23:00:00Z"), werte("1"));
    lager.partitionen.remove(YearMonth.of(2027, 2));

    var ereignisse = verarbeite(alt, kuenftig);

    assertThat(posten(0)).isEqualTo("ABGEWIESEN 0 ZEITRAUM_AUSSERHALB_FENSTER");
    assertThat(ereignisse)
        .containsExactly(
            abgewiesen(ereignisse, 0, Abweisungsgrund.ZEITRAUM_AUSSERHALB_FENSTER, -1));
    assertThat(posten(1)).isEqualTo("OFFEN 0");
    assertThat(zeile(1).posten.faelligUm()).isEqualTo(JETZT.plus(Duration.ofMinutes(5)));
    assertThat(lager.partitionen).contains(YearMonth.of(2027, 2));
    assertThat(lager.partitionen).doesNotContain(YearMonth.of(2023, 10), YearMonth.of(2027, 3));
    assertThat(lager.partitionen).contains(YearMonth.of(2023, 11));
  }

  @Test
  void zaehlerstaendeWerdenGeschriebenDoppeltOderAbgewiesen() {
    var melo = kennungen.melo();
    var ereignisse = verarbeite(staende(melo, TAG, "1000", "500"));

    var importiert = (MesswerteImportiert) ereignisse.getFirst();
    assertThat(importiert.art()).isEqualTo(Messwertart.ZAEHLERSTAND);
    assertThat(importiert.zeitreihen())
        .extracting(
            ImportierteZeitreihe::geraet, ImportierteZeitreihe::beginn, ImportierteZeitreihe::ende)
        .containsOnly(tuple(Optional.of("G1"), TAG, TAG));
    assertThat(lager.staende).hasSize(2);

    assertThat(verarbeite(staende(melo, TAG, "1000", "500"))).isEmpty();
    assertThat(posten(1)).isEqualTo("DUBLETTE 0");
    assertThat(zeile(1).lieferung).isEqualTo(lager.lieferung(nachrichtIds.getFirst()).id);

    var abgewiesen = verarbeite(staende(melo, TAG, "1000", "501"));
    assertThat(abgewiesen)
        .containsExactly(abgewiesen(abgewiesen, 2, Abweisungsgrund.ZAEHLERSTAND_OHNE_STORNO, -1));
  }

  @Test
  void neuerZaehlerstandNebenGleichemWirdNurFuerDenNeuenGeschrieben() {
    var melo = kennungen.melo();
    verarbeite(staende(melo, TAG, "1000", "500"));
    var hochtarif = staende(melo, TAG, "1000", "500");
    var nurHochtarif =
        mitPositionen(
            hochtarif, List.of(hochtarif.messreihen().getFirst().positionen().getFirst()));
    var mitDrittem =
        mitPositionen(
            hochtarif,
            List.of(
                hochtarif.messreihen().getFirst().positionen().getFirst(),
                new Mscons.Position(
                    3,
                    "1-1:1.8.3",
                    "SRW",
                    hochtarif.messreihen().getFirst().positionen().getFirst().werte())));

    assertThat(verarbeite(nurHochtarif)).isEmpty();
    var ereignisse = verarbeite(mitDrittem);

    assertThat(((MesswerteImportiert) ereignisse.getFirst()).zeitreihen())
        .extracting(ImportierteZeitreihe::obis)
        .containsExactly("1-1:1.8.3");
  }

  @Test
  void ruecklaufWirdGemeldetUndMitDemStornoGeschlossen() {
    var melo = kennungen.melo();
    verarbeite(staende(melo, VORTAG, "1000", "500"));
    var rueckwaerts = staende(melo, TAG, "999", "501");
    var gemeldet = verarbeite(rueckwaerts);

    assertThat(gemeldet.getFirst())
        .isInstanceOfSatisfying(
            MesswertUnplausibel.class,
            befund -> {
              assertThat(befund.regel()).isEqualTo(Plausibilitaetsregel.RUECKLAUF);
              assertThat(befund.obis()).isEqualTo(Messwertnachrichten.OBIS_HOCHTARIF);
            });

    var storno = verarbeite(nachrichten.storno(rueckwaerts));

    assertThat(storno)
        .singleElement()
        .isInstanceOfSatisfying(
            MesswertUnplausibel.class,
            befund -> {
              assertThat(befund.geschlossen()).isTrue();
              assertThat(befund.regel()).isEqualTo(Plausibilitaetsregel.RUECKLAUF);
              assertThat(befund.obis()).isEqualTo(Messwertnachrichten.OBIS_HOCHTARIF);
            });
    assertThat(lager.offeneBefunde()).isEmpty();
    assertThat(posten(2)).isEqualTo("ERLEDIGT 0");
    assertThat(lager.lieferung(nachrichtIds.get(1)).status).isEqualTo("STORNIERT");
    assertThat(lager.lieferung(nachrichtIds.get(1)).storniertDurch)
        .isEqualTo(lager.lieferung(nachrichtIds.get(2)).id);
    assertThat(lager.lieferung(nachrichtIds.get(2)).neu.art()).isEqualTo("STORNO");
    assertThat(lager.lieferung(nachrichtIds.get(2)).neu.meldepunkt()).isEmpty();
    assertThat(lager.staende).filteredOn(stand -> stand.storniert()[0]).hasSize(2);
  }

  @Test
  void stornoWartetAufDasOriginalUndWirdDanachAbgewiesen() {
    var storno = nachrichten.storno(staende(kennungen.melo(), TAG, "1", "2"));
    verarbeite(storno);

    assertThat(posten(0)).isEqualTo("OFFEN 0");
    assertThat(zeile(0).posten.faelligUm()).isEqualTo(JETZT.plus(Duration.ofMinutes(10)));

    uhr.stellen(JETZT.plus(Duration.ofMinutes(59)));
    weiter();
    assertThat(posten(0)).isEqualTo("OFFEN 0");

    uhr.stellen(JETZT.plus(Duration.ofMinutes(69)));
    var ereignisse = weiter();

    assertThat(posten(0)).isEqualTo("ABGEWIESEN 0 STORNO_OHNE_BEZUG");
    assertThat(ereignisse)
        .containsExactly(abgewiesen(ereignisse, 0, Abweisungsgrund.STORNO_OHNE_BEZUG, -1));
    assertThat(lager.lieferung(nachrichtIds.getFirst()).neu.art()).isEqualTo("STORNO");
  }

  @Test
  void stornoEinesLastgangsOderEinesStornosWirdAbgewiesenZweiterStornoIstDublette() {
    var lastgang = lastgang(kennungen.malo(), "1");
    var stand = staende(kennungen.melo(), TAG, "1", "2");
    var erster = nachrichten.storno(stand);
    verarbeite(lastgang, stand, erster);

    verarbeite(nachrichten.storno(lastgang));
    verarbeite(spaeter.storno(stand));
    verarbeite(nachrichten.storno(erster));

    assertThat(posten(3)).isEqualTo("ABGEWIESEN 0 STORNO_FUER_LASTGANG");
    assertThat(posten(4)).isEqualTo("DUBLETTE 0");
    assertThat(zeile(4).lieferung).isEqualTo(lager.lieferung(nachrichtIds.get(1)).id);
    assertThat(posten(5)).isEqualTo("OFFEN 0");
  }

  @Test
  void energiemengeWirdGeschriebenGemeldetUndGegenDenBestandGeprueft() {
    var malo = kennungen.malo();
    var ende = TAG.plus(Duration.ofDays(1));
    var negativ =
        nachrichten.energiemenge(msb, lieferant, malo, "K1", TAG, ende, new BigDecimal("-3"));

    var ereignisse = verarbeite(negativ);

    assertThat(ereignisse)
        .extracting(ereignis -> ereignis.getClass().getSimpleName())
        .containsExactly("MesswertUnplausibel", "MesswerteImportiert");
    var importiert = (MesswerteImportiert) ereignisse.getLast();
    assertThat(importiert.art()).isEqualTo(Messwertart.ENERGIEMENGE);
    assertThat(importiert.zeitreihen().getFirst().beginn()).isEqualTo(TAG);
    assertThat(importiert.zeitreihen().getFirst().ende()).isEqualTo(ende);
    assertThat(lager.mengen).hasSize(1);

    assertThat(
            verarbeite(
                nachrichten.energiemenge(
                    msb, lieferant, malo, "K1", TAG, ende, new BigDecimal("-3"))))
        .isEmpty();
    assertThat(posten(1)).isEqualTo("DUBLETTE 0");
    verarbeite(nachrichten.energiemenge(msb, lieferant, malo, "K1", TAG, ende, BigDecimal.ONE));
    assertThat(posten(2)).isEqualTo("ABGEWIESEN 0 ZAEHLERSTAND_OHNE_STORNO");
  }

  @Test
  void energiemengeAnDerMesslokationOderAlsKorrekturIstNieNegativBefund() {
    var ende = TAG.plus(Duration.ofDays(1));
    var menge =
        nachrichten.energiemenge(
            msb, lieferant, kennungen.malo(), "K1", TAG, ende, new BigDecimal("-3"));
    var anMelo =
        mitReihe(
            menge,
            new Mscons.Messreihe(
                Optional.of(kennungen.melo()),
                Optional.empty(),
                Optional.empty(),
                Optional.of("K1"),
                menge.messreihen().getFirst().positionen()));
    var korrektur =
        new Mscons(
            menge.kopf(),
            menge.dokumentenname(),
            "K" + menge.dokumentennummer(),
            menge.nachrichtenfunktion(),
            menge.nachrichtendatum(),
            menge.pruefidentifikator(),
            Optional.empty(),
            Optional.of("AFN1"),
            menge.absender(),
            menge.empfaenger(),
            List.of(
                new Mscons.Messreihe(
                    Optional.of(kennungen.malo()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of("K1"),
                    menge.messreihen().getFirst().positionen())));

    assertThat(verarbeite(anMelo, korrektur)).allMatch(MesswerteImportiert.class::isInstance);
  }

  @Test
  void neueEnergiemengeNebenGleicherWirdNurFuerDieNeueGeschrieben() {
    var malo = kennungen.malo();
    var ende = TAG.plus(Duration.ofDays(1));
    var erste = nachrichten.energiemenge(msb, lieferant, malo, "K1", TAG, ende, BigDecimal.ONE);
    verarbeite(erste);
    var position = erste.messreihen().getFirst().positionen().getFirst();
    var zweiPerioden =
        mitPositionen(
            nachrichten.energiemenge(msb, lieferant, malo, "K1", TAG, ende, BigDecimal.ONE),
            List.of(
                new Mscons.Position(
                    1,
                    position.kennzahl(),
                    "SRW",
                    List.of(
                        position.werte().getFirst(),
                        new Mscons.Messwert(
                            Mscons.Messwertstatus.WAHRER_WERT,
                            BigDecimal.TWO,
                            Optional.of("KWH"),
                            new Mscons.Messperiode(ende, ende.plus(Duration.ofDays(1))))))));

    var ereignisse = verarbeite(zweiPerioden);

    assertThat(((MesswerteImportiert) ereignisse.getFirst()).zeitreihen())
        .singleElement()
        .satisfies(zeitreihe -> {
          assertThat(zeitreihe.beginn()).isEqualTo(ende);
          assertThat(zeitreihe.ende()).isEqualTo(ende.plus(Duration.ofDays(1)));
          assertThat(zeitreihe.anzahl()).isOne();
        });
  }

  @Test
  void unverwertbareLesungStehtNurImPosten() {
    lager.anlegen(
        new Neuerposten(
            lieferant.id(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "13025",
            Optional.empty(),
            JETZT));
    var posten = lager.beanspruchen(JETZT, 1).getFirst();

    var ereignisse =
        verarbeitung.verarbeite(
            new Postenlesung(
                posten, new Leseergebnis.Unverwertbar(Abweisungsgrund.UNVERWERTBAR, "kaputt")),
            new HashMap<>());

    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(
            MesswertlieferungAbgewiesen.class,
            abgewiesen -> {
              assertThat(abgewiesen.grund()).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
              assertThat(abgewiesen.nachricht()).isEqualTo(posten.nachricht());
              assertThat(abgewiesen.mandant()).isEqualTo(lieferant.id());
              assertThat(abgewiesen.bezugsnachricht()).isEmpty();
            });
    assertThat(lager.posten.get(posten.id()).toString()).isEqualTo("ABGEWIESEN 0 UNVERWERTBAR");
    assertThat(lager.posten.get(posten.id()).lieferung).isNull();
    assertThat(lager.lieferungen).isEmpty();
  }

  @Test
  void fehlschlagWirdNachEinerUndFuenfMinutenWiederholtUndDannAufgegeben() {
    lager.anlegen(
        new Neuerposten(
            lieferant.id(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "13025",
            Optional.empty(),
            JETZT));
    var ausnahme = new IllegalStateException("Gift");

    assertThat(verarbeitung.fehlschlag(lager.beanspruchen(JETZT, 1).getFirst(), ausnahme))
        .isEmpty();
    var zeile = zeile(0);
    assertThat(zeile.toString()).isEqualTo("OFFEN 1 IllegalStateException");
    assertThat(zeile.posten.faelligUm()).isEqualTo(JETZT.plus(Duration.ofMinutes(1)));

    assertThat(verarbeitung.fehlschlag(zeile.posten, ausnahme)).isEmpty();
    assertThat(zeile.toString()).isEqualTo("OFFEN 2 IllegalStateException");
    assertThat(zeile.posten.faelligUm()).isEqualTo(JETZT.plus(Duration.ofMinutes(5)));

    var ereignisse = verarbeitung.fehlschlag(zeile.posten, ausnahme);
    assertThat(zeile.toString()).isEqualTo("FEHLGESCHLAGEN 3 TECHNISCH");
    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(
            MesswertlieferungAbgewiesen.class,
            abgewiesen -> {
              assertThat(abgewiesen.grund()).isEqualTo(Abweisungsgrund.TECHNISCH);
              assertThat(abgewiesen.nachricht()).isEqualTo(zeile.posten.nachricht());
            });
  }

  private MesswertlieferungAbgewiesen abgewiesen(
      List<Object> ereignisse, int nachricht, Abweisungsgrund grund, int bezug) {
    var tatsaechlich = (MesswertlieferungAbgewiesen) ereignisse.getLast();
    return new MesswertlieferungAbgewiesen(
        tatsaechlich.ereignis(),
        lieferant.id(),
        nachrichtIds.get(nachricht),
        grund,
        bezug < 0 ? Optional.empty() : Optional.of(nachrichtIds.get(bezug)));
  }

  private List<Object> verarbeite(Mscons... neue) {
    for (var mscons : neue) {
      var nachricht = UUID.randomUUID();
      nachrichtIds.add(nachricht);
      lager.anlegen(
          new Neuerposten(
              mscons.empfaenger().id(),
              nachricht,
              UUID.randomUUID(),
              mscons.pruefidentifikator().alsText(),
              Optional.empty(),
              JETZT));
      gelesen.put(nachricht, mscons);
    }
    return weiter();
  }

  private List<Object> weiter() {
    var ereignisse = new ArrayList<Object>();
    for (var posten : lager.beanspruchen(uhr.instant(), 50)) {
      var lesung =
          leser.lesen(
              gelesen.get(posten.nachricht()),
              posten.mandant(),
              posten.nachricht(),
              posten.interchange());
      var zeitreihen = new HashMap<Zeitreihenschluessel, Zeitreihe>();
      if (lesung instanceof Leseergebnis.Gelesen(var lieferung, var _)) {
        lager.anlegen(
            teile(lieferung).stream()
                .map(teil -> new NeueZeitreihe(teil.schluessel(), teil.einheit()))
                .toList(),
            JETZT);
      }
      lager
          .zeitreihen
          .values()
          .forEach(zeitreihe -> zeitreihen.put(zeitreihe.schluessel(), zeitreihe));
      ereignisse.addAll(verarbeitung.verarbeite(new Postenlesung(posten, lesung), zeitreihen));
    }
    return ereignisse;
  }

  private static List<? extends Lieferungsteil<?>> teile(Lieferung lieferung) {
    return switch (lieferung) {
      case Lieferung.Lastganglieferung lastgang -> lastgang.teile();
      case Lieferung.Zaehlerstandslieferung staende -> staende.teile();
      case Lieferung.Energiemengenlieferung mengen -> mengen.teile();
      case Lieferung.Stornolieferung _ -> List.of();
    };
  }

  private String posten(int index) {
    return zeile(index).toString();
  }

  private Testlager.Postenzeile zeile(int index) {
    return lager.posten.values().stream().toList().get(index);
  }

  private Mscons lastgang(MaloId malo, String... mengen) {
    return nachrichten.lastgangMarktlokation(msb, lieferant, malo, TAG, werte(mengen));
  }

  private Mscons staende(MeloId melo, Instant zeitpunkt, String hoch, String nieder) {
    return nachrichten.zaehlerstaende(
        msb,
        lieferant,
        melo,
        "G1",
        zeitpunkt,
        LocalDate.of(2026, 11, 21),
        new BigDecimal(hoch),
        new BigDecimal(nieder));
  }

  private static List<BigDecimal> werte(String... mengen) {
    return Stream.of(mengen).map(BigDecimal::new).toList();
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

  private static Mscons mitPositionen(Mscons mscons, List<Mscons.Position> positionen) {
    var reihe = mscons.messreihen().getFirst();
    return mitReihe(
        mscons,
        new Mscons.Messreihe(
            reihe.meldepunkt(),
            reihe.uebertragungszeitraum(),
            reihe.geraetenummer(),
            reihe.konfigurationsId(),
            positionen));
  }

  private static Mscons mitReihe(Mscons mscons, Mscons.Messreihe reihe) {
    return new Mscons(
        mscons.kopf(),
        mscons.dokumentenname(),
        mscons.dokumentennummer(),
        mscons.nachrichtenfunktion(),
        mscons.nachrichtendatum(),
        mscons.pruefidentifikator(),
        mscons.stornoreferenz(),
        mscons.anforderungsreferenz(),
        mscons.absender(),
        mscons.empfaenger(),
        List.of(reihe));
  }
}
