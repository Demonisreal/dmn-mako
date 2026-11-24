package de.dmnsoftware.simulator.netzbetreiber;

import static de.dmnsoftware.simulator.verhalten.Altlieferantmodus.ZUSTIMMEN;
import static de.dmnsoftware.simulator.verhalten.Aperakmodus.ABWEISEN;
import static de.dmnsoftware.simulator.verhalten.Aperakmodus.NORMAL;
import static de.dmnsoftware.simulator.verhalten.Aperakmodus.SCHWEIGEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.AndereAnmeldungInBearbeitung;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.AnforderungenNichtErfuellbar;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.KeineMarktkommunikation;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.Vorlauffrist;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.WiderspruchAltlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Ablehnung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Abweisung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Anerkennung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beschaedigt;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Bestaetigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.ExistierendeZuordnung;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Widerspruch;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Zustimmung;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Schweigen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class NetzbetreiberTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  private static final Instant MONTAG_VORMITTAG = berlin("2026-11-23T10:15:00");

  private final Testkennungen kennungen = new Testkennungen(23);

  private final String netzbetreiber = kennungen.codenummer().id();

  private final String lfn = kennungen.codenummer().id();

  private final String lfa = kennungen.codenummer().id();

  private final String malo = kennungen.malo().id();

  private final Verhalten verhalten = new Verhalten(NORMAL, new Normal(), ZUSTIMMEN);

  private final AtomicInteger nummern = new AtomicInteger();

  @Test
  void freieMarktlokationWirdSofortBestaetigt() {
    var gebiet = gebiet(frei(malo));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(new Anerkennung(anmeldung), new Bestaetigung(anmeldung, BEGINN));
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung())
        .contains(new Zuordnung(lfn, BEGINN));
  }

  @Test
  void bestehendeZuordnungGehtAnDenNeuenUndDenAltenLieferanten() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(
            new Anerkennung(anmeldung),
            new ExistierendeZuordnung(anmeldung, lfa),
            new Beendigungsanfrage("NB1", anmeldung, LocalDate.of(2026, 11, 23), lfa));
  }

  @Test
  void auchDerZugeordneteLieferantSelbstBekommtDieAnfrage() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfn)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .contains(new ExistierendeZuordnung(anmeldung, lfn))
        .anySatisfy(antwort -> assertThat(antwort).isInstanceOf(Beendigungsanfrage.class));
  }

  @Test
  void zuordnungAbEinemSpaeterenTagZaehltZumBeginnNicht() {
    var nb =
        netzbetreiber(
            gebiet(
                new Marktlokation(
                    malo, Optional.of(new Zuordnung(lfa, BEGINN.plusDays(1))), true)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).contains(new Bestaetigung(anmeldung, BEGINN));
  }

  @Test
  void zustimmungDesAltlieferantenBestaetigtUndBeendetDessenZuordnung() {
    var gebiet = gebiet(zugeordnet(malo, lfa));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Zustimmung("NB1", "A36", berlin("2026-11-24T08:30:00"))))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung())
        .contains(new Zuordnung(lfn, BEGINN));
  }

  @Test
  void widerspruchDesAltlieferantenLehntMitA50UndDessenCodeAb() {
    var gebiet = gebiet(zugeordnet(malo, lfa));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    var antworten = nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T08:30:00")));

    assertThat(antworten)
        .containsExactly(new Ablehnung(anmeldung, new WiderspruchAltlieferant(lfa, "A35")));
    var grund = ((Ablehnung) antworten.getFirst()).grund();
    assertThat(grund.code()).isEqualTo("A50");
    assertThat(grund.ebd()).isEqualTo("E_0623");
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung().orElseThrow().lieferant())
        .isEqualTo(lfa);
  }

  @Test
  void uebergangenerWiderspruchBestaetigtErstImFolgendenTakt() {
    verhalten.umschalten(Widerspruchsmodus.UEBERGEHEN);
    var gebiet = gebiet(zugeordnet(malo, lfa));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T08:30:00"))))
        .isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T08:30:00"))).isEmpty();
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung().orElseThrow().lieferant())
        .isEqualTo(lfa);
    assertThat(nb.tick(berlin("2026-11-24T08:30:00")))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung())
        .contains(new Zuordnung(lfn, BEGINN));
    assertThat(nb.tick(berlin("2026-11-24T08:31:00"))).isEmpty();
  }

  @Test
  void uebergangenerWiderspruchWartetAufDieVerspaetung() {
    verhalten.umschalten(Widerspruchsmodus.UEBERGEHEN);
    verhalten.umschalten(new Verspaetet(Duration.ofHours(2)));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T08:30:00"))))
        .isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T08:30:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T08:31:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T12:59:59"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T13:00:00")))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
  }

  @Test
  void widerspruchMitA30FuehrtNichtZurAblehnung() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A30", berlin("2026-11-24T08:30:00"))))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
  }

  @Test
  void schweigtDerAltlieferantGiltNachNeunUhrDieZustimmung() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.tick(berlin("2026-11-24T09:00:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T09:00:01")))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
    assertThat(nb.tick(berlin("2026-11-24T09:30:00"))).isEmpty();
  }

  @Test
  void antwortUmNeunUhrIstNochRechtzeitig() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T09:00:00"))))
        .containsExactly(new Ablehnung(anmeldung, new WiderspruchAltlieferant(lfa, "A35")));
  }

  @Test
  void verspaeteterWiderspruchVorDemTaktGiltAlsZustimmung() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T09:00:01"))))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
  }

  @Test
  void antwortNachDerFiktionIstUnerheblich() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    nb.verarbeite(anmeldung(BEGINN, MONTAG_VORMITTAG));
    nb.tick(berlin("2026-11-24T09:01:00"));

    assertThat(nb.verarbeite(new Widerspruch("NB1", "A35", berlin("2026-11-24T08:59:00"))))
        .isEmpty();
  }

  @Test
  void antwortAufEineUnbekannteAnfrageWirdIgnoriert() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    nb.verarbeite(anmeldung(BEGINN, MONTAG_VORMITTAG));

    assertThat(nb.verarbeite(new Zustimmung("FREMD", "A36", berlin("2026-11-24T08:00:00"))))
        .isEmpty();
  }

  @Test
  void fiktionNachEinemFreitagGreiftErstAmMontag() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(LocalDate.of(2026, 12, 1), berlin("2026-11-27T16:00:00"));
    nb.verarbeite(anmeldung);

    assertThat(nb.tick(berlin("2026-11-28T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-29T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-30T09:00:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-30T09:00:01")))
        .contains(new Bestaetigung(anmeldung, LocalDate.of(2026, 12, 1)));
  }

  @Test
  void fiktionUeberWeihnachtenGreiftErstAmNaechstenWerktag() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(LocalDate.of(2026, 12, 29), berlin("2026-12-23T14:00:00"));
    nb.verarbeite(anmeldung);

    assertThat(nb.tick(berlin("2026-12-24T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-12-25T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-12-28T09:00:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-12-28T09:00:01")))
        .contains(new Bestaetigung(anmeldung, LocalDate.of(2026, 12, 29)));
  }

  @Test
  void uebertragungstagGiltInDeutscherZeit() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(LocalDate.of(2026, 11, 26), Instant.parse("2026-11-23T23:30:00Z"));

    assertThat(nb.verarbeite(anmeldung))
        .contains(new Beendigungsanfrage("NB1", anmeldung, LocalDate.of(2026, 11, 24), lfa));
    assertThat(nb.tick(berlin("2026-11-24T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-25T09:00:01"))).hasSize(2);
  }

  @ParameterizedTest(name = "ÜZ {0}, Beginn {1}: abgelehnt {2}")
  @CsvSource({
    "2026-11-23T10:15:00, 2026-11-24, true",
    "2026-11-23T10:15:00, 2026-11-25, false",
    "2026-11-23T23:59:59, 2026-11-25, false",
    "2026-11-24T00:30:00, 2026-11-25, true",
    "2026-11-27T16:00:00, 2026-11-30, true",
    "2026-11-27T16:00:00, 2026-12-01, false",
    "2026-11-28T23:00:00, 2026-12-01, false",
    "2026-11-29T23:00:00, 2026-12-01, false",
    "2026-11-30T08:00:00, 2026-12-01, true",
    "2026-12-23T14:00:00, 2026-12-28, true",
    "2026-12-23T14:00:00, 2026-12-29, false",
    "2026-12-30T14:00:00, 2027-01-04, true",
    "2026-12-30T14:00:00, 2027-01-05, false"
  })
  void vorlauffrist(String uebertragungszeitpunkt, LocalDate beginn, boolean abgelehnt) {
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = anmeldung(beginn, berlin(uebertragungszeitpunkt));

    assertThat(nb.verarbeite(anmeldung).contains(new Ablehnung(anmeldung, new Vorlauffrist())))
        .isEqualTo(abgelehnt);
  }

  @Test
  void stillgelegteMarktlokationWirdMitA02Abgelehnt() {
    var nb = netzbetreiber(gebiet(new Marktlokation(malo, Optional.empty(), false)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(
            new Anerkennung(anmeldung), new Ablehnung(anmeldung, new KeineMarktkommunikation()));
  }

  @Test
  void lieferantOhneZuordnungsermaechtigungWirdMitA05Abgelehnt() {
    var nb =
        netzbetreiber(new Netzgebiet(netzbetreiber, List.of(zugeordnet(malo, lfa)), Set.of(lfn)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(
            new Anerkennung(anmeldung),
            new Ablehnung(anmeldung, new AnforderungenNichtErfuellbar()));
  }

  @Test
  void vorlauffristWirdVorDerStilllegungGeprueft() {
    var nb = netzbetreiber(gebiet(new Marktlokation(malo, Optional.empty(), false)));
    var anmeldung = anmeldung(BEGINN.minusDays(1), MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).contains(new Ablehnung(anmeldung, new Vorlauffrist()));
  }

  @Test
  void zweiteAnmeldungWaehrendDerErstenWirdMitA06Abgelehnt() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    nb.verarbeite(anmeldung(BEGINN, MONTAG_VORMITTAG));
    var zweite =
        new Anmeldung(
            "V2",
            malo,
            BEGINN.plusDays(5),
            kennungen.codenummer().id(),
            berlin("2026-11-23T12:00:00"));

    var antworten = nb.verarbeite(zweite);

    var grund =
        new AndereAnmeldungInBearbeitung(
            BEGINN, Optional.of(Instant.parse("2026-11-24T10:00:00Z")));
    assertThat(antworten).containsExactly(new Anerkennung(zweite), new Ablehnung(zweite, grund));
    assertThat(grund.code()).isEqualTo("A06");
    assertThat(grund.ebd()).isEqualTo("E_0622");
  }

  @Test
  void nachDerBestaetigungIstDerNeueLieferantDerAltlieferant() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    nb.verarbeite(anmeldung(BEGINN, MONTAG_VORMITTAG));
    nb.verarbeite(new Zustimmung("NB1", "A36", berlin("2026-11-24T08:00:00")));
    var dritter = kennungen.codenummer().id();
    var naechste =
        new Anmeldung(
            "V3", malo, LocalDate.of(2026, 12, 3), dritter, berlin("2026-11-30T10:00:00"));

    assertThat(nb.verarbeite(naechste)).contains(new ExistierendeZuordnung(naechste, lfn));
  }

  @Test
  void unbekannteMarktlokationWirdPerAperakMitZ14Abgewiesen() {
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = new Anmeldung("V1", kennungen.malo().id(), BEGINN, lfn, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).containsExactly(new Abweisung(anmeldung, "Z14"));
  }

  @Test
  void abweisendeAperakBeendetDieVerarbeitung() {
    verhalten.umschalten(ABWEISEN);
    var gebiet = gebiet(frei(malo));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).containsExactly(new Abweisung(anmeldung, "Z14"));
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung()).isEmpty();
    verhalten.umschalten(NORMAL);
    assertThat(nb.verarbeite(anmeldung)).contains(new Bestaetigung(anmeldung, BEGINN));
  }

  @Test
  void schweigendeAperakLaesstNurDieAperakWeg() {
    verhalten.umschalten(SCHWEIGEN);
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    var unbekannt = new Anmeldung("V9", kennungen.malo().id(), BEGINN, lfn, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).containsExactly(new Bestaetigung(anmeldung, BEGINN));
    assertThat(nb.verarbeite(unbekannt)).isEmpty();
  }

  @Test
  void schweigenderNetzbetreiberSchicktNurDieAperak() {
    verhalten.umschalten(new Schweigen());
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).containsExactly(new Anerkennung(anmeldung));
    assertThat(nb.tick(berlin("2026-11-30T12:00:00"))).isEmpty();
    verhalten.umschalten(new Normal());
    assertThat(nb.verarbeite(anmeldung)).contains(new ExistierendeZuordnung(anmeldung, lfa));
  }

  @ParameterizedTest
  @EnumSource(
      value = Ablehnungscode.class,
      names = {"A02", "A05", "A07"})
  void ablehnenLehntOhnePruefungMitDemCodeAb(Ablehnungscode code) {
    verhalten.umschalten(new Ablehnen(code));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN.plusDays(10), MONTAG_VORMITTAG);

    var antworten = nb.verarbeite(anmeldung);

    assertThat(antworten).hasSize(2).first().isEqualTo(new Anerkennung(anmeldung));
    assertThat(((Ablehnung) antworten.getLast()).grund().code()).isEqualTo(code.name());
  }

  @Test
  void erzwungenesA06NenntDieEigeneAnmeldung() {
    verhalten.umschalten(new Ablehnen(Ablehnungscode.A06));
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung))
        .contains(
            new Ablehnung(
                anmeldung,
                new AndereAnmeldungInBearbeitung(
                    BEGINN, Optional.of(Instant.parse("2026-11-24T10:00:00Z")))));
  }

  @Test
  void verspaeteteAntwortKommtErstNachElfUhrPlusVerspaetung() {
    verhalten.umschalten(new Verspaetet(Duration.ofMinutes(30)));
    var gebiet = gebiet(frei(malo));
    var nb = netzbetreiber(gebiet);
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    assertThat(nb.verarbeite(anmeldung)).containsExactly(new Anerkennung(anmeldung));
    assertThat(nb.tick(berlin("2026-11-24T11:29:59"))).isEmpty();
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung()).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T11:30:00")))
        .containsExactly(new Bestaetigung(anmeldung, BEGINN));
    assertThat(gebiet.marktlokation(malo).orElseThrow().zuordnung()).isPresent();
  }

  @Test
  void verspaetetNachFiktionKommenBestaetigungUndBeendigungZusammen() {
    verhalten.umschalten(new Verspaetet(Duration.ofMinutes(30)));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.tick(berlin("2026-11-24T09:00:01"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T11:30:00")))
        .containsExactly(
            new Bestaetigung(anmeldung, BEGINN), new Beendigung("NB2", malo, BEGINN, lfa));
  }

  @Test
  void einTaktNachDerFreigabeErledigtFiktionUndVerspaetungAufEinmal() {
    verhalten.umschalten(new Verspaetet(Duration.ofMinutes(30)));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    assertThat(nb.tick(berlin("2026-11-24T12:00:00"))).hasSize(2);
  }

  @Test
  void verspaeteteAblehnungBlockiertDieMarktlokationBisZurFreigabe() {
    verhalten.umschalten(new Verspaetet(Duration.ofHours(1)));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var erste = anmeldung(BEGINN.minusDays(1), MONTAG_VORMITTAG);
    nb.verarbeite(erste);
    verhalten.umschalten(new Normal());
    var zweite = new Anmeldung("V2", malo, BEGINN, lfn, berlin("2026-11-23T11:00:00"));

    assertThat(nb.verarbeite(zweite))
        .contains(
            new Ablehnung(
                zweite,
                new AndereAnmeldungInBearbeitung(
                    BEGINN.minusDays(1), Optional.of(Instant.parse("2026-11-24T10:00:00Z")))));
    assertThat(nb.tick(berlin("2026-11-24T12:00:00")))
        .containsExactly(new Ablehnung(erste, new Vorlauffrist()));
  }

  @Test
  void modusGiltAbDemEingangDerAnmeldung() {
    verhalten.umschalten(new Verspaetet(Duration.ofMinutes(30)));
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);
    verhalten.umschalten(new Normal());

    assertThat(nb.tick(berlin("2026-11-24T11:00:00"))).isEmpty();
    assertThat(nb.tick(berlin("2026-11-24T11:30:00"))).hasSize(1);
  }

  @Test
  void kaputtBeschaedigtNurDieEndantwort() {
    verhalten.umschalten(new Kaputt(Kaputtart.AHB));
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    nb.verarbeite(anmeldung);

    var antworten = nb.verarbeite(new Zustimmung("NB1", "A36", berlin("2026-11-24T08:00:00")));

    assertThat(antworten)
        .containsExactly(
            new Beschaedigt(new Bestaetigung(anmeldung, BEGINN), Kaputtart.AHB),
            new Beendigung("NB2", malo, BEGINN, lfa));
  }

  @Test
  void empfaengerIstDerAnmeldendeOderDerAltlieferant() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);

    var anLfn =
        List.<Antwort>of(
            new Anerkennung(anmeldung),
            new Abweisung(anmeldung, "Z14"),
            new ExistierendeZuordnung(anmeldung, lfa),
            new Bestaetigung(anmeldung, BEGINN),
            new Ablehnung(anmeldung, new Vorlauffrist()),
            new Beschaedigt(new Bestaetigung(anmeldung, BEGINN), Kaputtart.SYNTAX));
    var anLfa =
        List.<Antwort>of(
            new Beendigungsanfrage("NB1", anmeldung, LocalDate.of(2026, 11, 23), lfa),
            new Beendigung("NB2", malo, BEGINN, lfa));

    assertThat(anLfn).allSatisfy(antwort -> assertThat(antwort.empfaenger()).isEqualTo(lfn));
    assertThat(anLfa).allSatisfy(antwort -> assertThat(antwort.empfaenger()).isEqualTo(lfa));
    assertThat(nb.verarbeite(anmeldung))
        .extracting(Antwort::empfaenger)
        .containsExactly(lfn, lfn, lfa);
  }

  @Test
  void simulierterAltlieferantSchliesstDenKreis() {
    var altlieferant = new Altlieferant(verhalten);
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var anmeldung = anmeldung(BEGINN, MONTAG_VORMITTAG);
    var anfrage = (Beendigungsanfrage) nb.verarbeite(anmeldung).getLast();
    var antwort = altlieferant.beantworte(anfrage, berlin("2026-11-23T10:16:00")).orElseThrow();

    assertThat(nb.verarbeite(antwort)).contains(new Bestaetigung(anmeldung, BEGINN));
  }

  @Test
  void ohneKalenderjahrGiltDieAnmeldungAlsFristgerechtUndEsGibtKeineFiktion() {
    var nb = netzbetreiber(gebiet(zugeordnet(malo, lfa)));
    var beginn = LocalDate.of(2028, 1, 5);
    var anmeldung = anmeldung(beginn, berlin("2027-12-30T10:00:00"));

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(
            new Anerkennung(anmeldung),
            new ExistierendeZuordnung(anmeldung, lfa),
            new Beendigungsanfrage("NB1", anmeldung, LocalDate.of(2027, 12, 30), lfa));
    assertThat(nb.tick(berlin("2028-02-01T12:00:00"))).isEmpty();

    var zweite = new Anmeldung("V2", malo, beginn, lfn, berlin("2027-12-30T11:00:00"));
    assertThat(nb.verarbeite(zweite))
        .contains(
            new Ablehnung(zweite, new AndereAnmeldungInBearbeitung(beginn, Optional.empty())));

    assertThat(nb.verarbeite(new Zustimmung("NB1", "A36", berlin("2028-01-03T08:00:00"))))
        .containsExactly(
            new Bestaetigung(anmeldung, beginn), new Beendigung("NB2", malo, beginn, lfa));
  }

  @Test
  void verspaetetOhneKalenderjahrAntwortetSofort() {
    verhalten.umschalten(new Verspaetet(Duration.ofMinutes(30)));
    var nb = netzbetreiber(gebiet(frei(malo)));
    var anmeldung = anmeldung(LocalDate.of(2028, 1, 5), berlin("2027-12-30T10:00:00"));

    assertThat(nb.verarbeite(anmeldung))
        .containsExactly(
            new Anerkennung(anmeldung), new Bestaetigung(anmeldung, LocalDate.of(2028, 1, 5)));
  }

  @Test
  void netzgebietKenntSeinenNetzbetreiberUndKeineDoppeltenMarktlokationen() {
    assertThat(gebiet(frei(malo)).netzbetreiber()).isEqualTo(netzbetreiber);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> gebiet(frei(malo), zugeordnet(malo, lfa)))
        .withMessage(malo + " steht doppelt im Netzgebiet");
  }

  private Netzbetreiber netzbetreiber(Netzgebiet gebiet) {
    return new Netzbetreiber(gebiet, KALENDER, verhalten, () -> "NB" + nummern.incrementAndGet());
  }

  private Netzgebiet gebiet(Marktlokation... marktlokationen) {
    return new Netzgebiet(netzbetreiber, List.of(marktlokationen), Set.of());
  }

  private Anmeldung anmeldung(LocalDate beginn, Instant uebertragungszeitpunkt) {
    return new Anmeldung("V1", malo, beginn, lfn, uebertragungszeitpunkt);
  }

  private static Marktlokation frei(String id) {
    return new Marktlokation(id, Optional.empty(), true);
  }

  private static Marktlokation zugeordnet(String id, String lieferant) {
    return new Marktlokation(
        id, Optional.of(new Zuordnung(lieferant, LocalDate.of(2025, 1, 1))), true);
  }

  private static Instant berlin(String ortszeit) {
    return LocalDateTime.parse(ortszeit).atZone(ZoneId.of("Europe/Berlin")).toInstant();
  }
}
