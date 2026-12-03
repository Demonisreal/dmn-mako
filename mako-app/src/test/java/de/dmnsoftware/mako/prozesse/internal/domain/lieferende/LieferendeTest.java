package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.ANTWORT_LFA;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.APERAK;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.BEENDIGUNG;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.SCHLUSSWERT;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.ERLEDIGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.NICHT_BERECHENBAR;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.OFFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.KALENDERJAHR_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.WIDERSPRUCH_UEBERGANGEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUORDNUNGSENDE_UNZULAESSIG;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUSTIMMUNG_FINGIERT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.HOCH;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.NORMAL;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Widerspruch;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Zustimmung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortVersendet;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungEingegangen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungsfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BeendigungsantwortSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungBeenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangWiedereroeffnen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Verboten;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LieferendeTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  @Test
  void eroeffnungAntwortetSofortUndSetztBeideStichzeiten() {
    var eroeffnung =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2026, 11, 23), Optional.empty()), RECHNER);

    assertThat(eroeffnung.aktionen())
        .containsExactly(
            new BeendigungsantwortSenden(),
            new FristSetzen(
                ANTWORT_LFA,
                new Faellig(
                    Instant.parse("2026-11-24T08:00:00Z"),
                    Optional.of(Instant.parse("2026-11-24T07:00:00Z")))),
            new FristSetzen(
                BEENDIGUNG, new Faellig(Instant.parse("2026-11-24T11:00:00Z"), Optional.empty())));
    assertThat(eroeffnung.vorgang().entscheidung())
        .isEqualTo(new Zustimmung("A36", LocalDate.of(2026, 11, 25)));
    assertThat(eroeffnung.vorgang().fristen())
        .isEqualTo(Map.of(ANTWORT_LFA, OFFEN, BEENDIGUNG, OFFEN));
    assertThat(eroeffnung.vorgang().antwortQuittiert()).isFalse();
  }

  @ParameterizedTest(name = "ÜT {0}, Versand {1} ergibt {2}")
  @CsvSource({
    "2026-11-23, 2026-11-24T07:59:59Z, ZUGESTIMMT",
    "2026-11-23, 2026-11-24T08:00:00Z, ZUGESTIMMT",
    "2026-11-23, 2026-11-24T08:00:01Z, ZUSTIMMUNG_FINGIERT",
    "2026-07-13, 2026-07-14T06:59:59Z, ZUGESTIMMT",
    "2026-07-13, 2026-07-14T07:00:00Z, ZUGESTIMMT",
    "2026-07-13, 2026-07-14T07:00:01Z, ZUSTIMMUNG_FINGIERT",
    "2026-10-23, 2026-10-26T08:00:00Z, ZUGESTIMMT",
    "2026-10-23, 2026-10-26T08:00:01Z, ZUSTIMMUNG_FINGIERT"
  })
  void antwortZaehltBis9UhrDeutscherZeit(LocalDate uet, Instant versand, Lieferendestatus folge) {
    var vorgang = Lieferende.eroeffnen(anfrage(uet, Optional.empty()), RECHNER).vorgang();

    var schritt = vorgang.anwenden(new AntwortVersendet(versand), RECHNER);

    assertThat(schritt.nach()).isEqualTo(folge);
    assertThat(vorgang.fristen()).containsEntry(ANTWORT_LFA, ERLEDIGT);
  }

  @Test
  void verspaeteterWiderspruchWirdZurFiktionMitHoherPrioritaet() {
    var vorgang =
        Lieferende.eroeffnen(
                anfrage(LocalDate.of(2026, 11, 23), Optional.of(LocalDate.of(2027, 3, 31))),
                RECHNER)
            .vorgang();

    var schritt =
        vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-24T08:00:01Z")), RECHNER);

    assertThat(vorgang.entscheidung()).isEqualTo(new Widerspruch("A35"));
    assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ZUSTIMMUNG_FINGIERT);
    assertThat(schritt.aktionen()).contains(new KlaerungMelden(ZUSTIMMUNG_FINGIERT, HOCH));
    assertThat(vorgang.fristen()).doesNotContainKey(APERAK);
  }

  @Test
  void verspaeteteZustimmungWirdMitNormalerPrioritaetVermerkt() {
    var vorgang =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2026, 11, 23), Optional.empty()), RECHNER)
            .vorgang();

    var schritt =
        vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-24T09:30:00Z")), RECHNER);

    assertThat(schritt.aktionen()).contains(new KlaerungMelden(ZUSTIMMUNG_FINGIERT, NORMAL));
  }

  @Test
  void anerkennungVorDerVersandmeldungSetztKeineAperakFrist() {
    var vorgang =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2026, 11, 23), Optional.empty()), RECHNER)
            .vorgang();
    vorgang.anwenden(new Anerkannt(), RECHNER);

    var schritt =
        vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-23T16:00:00Z")), RECHNER);

    assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ZUGESTIMMT);
    assertThat(vorgang.antwortQuittiert()).isTrue();
    assertThat(vorgang.fristen()).doesNotContainKey(APERAK);
  }

  @Test
  void abweichendesZuordnungsendeDesNetzbetreibersGiltMitKlaerung() {
    var vorgang =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2026, 11, 23), Optional.empty()), RECHNER)
            .vorgang();
    vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-23T16:00:00Z")), RECHNER);

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 12, 1)), RECHNER);

    assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(schritt.aktionen())
        .contains(
            new BelieferungBeenden(LocalDate.of(2026, 12, 1)),
            new KlaerungMelden(ZUORDNUNGSENDE_UNZULAESSIG, HOCH));
    assertThat(vorgang.zuordnungsende()).contains(LocalDate.of(2026, 12, 1));
  }

  @Test
  void zweiteBeendigungMitAnderemEndeIstVerboten() {
    var vorgang =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2026, 11, 23), Optional.empty()), RECHNER)
            .vorgang();
    vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 11, 25)), RECHNER);

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 11, 26)), RECHNER);

    assertThat(schritt.uebergang()).isInstanceOf(Verboten.class);
    assertThat(vorgang.zuordnungsende()).contains(LocalDate.of(2026, 11, 25));
  }

  @Test
  void spaeteBeendigungNachGehaltenemWiderspruchEroeffnetDenVorgangWieder() {
    var vorgang =
        Lieferende.eroeffnen(
                anfrage(LocalDate.of(2026, 11, 23), Optional.of(LocalDate.of(2027, 3, 31))),
                RECHNER)
            .vorgang();
    vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-23T16:00:00Z")), RECHNER);
    vorgang.anwenden(new BeendigungsfristAbgelaufen(), RECHNER);

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 11, 25)), RECHNER);

    assertThat(schritt.von()).isEqualTo(Lieferendestatus.BELIEFERUNG_BLEIBT);
    assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(schritt.aktionen())
        .containsExactly(
            new VorgangWiedereroeffnen(),
            new BelieferungBeenden(LocalDate.of(2026, 11, 25)),
            new FristSetzen(
                SCHLUSSWERT,
                new Faellig(
                    Instant.parse("2026-11-30T23:00:00Z"),
                    Optional.of(Instant.parse("2026-11-29T23:00:00Z")))),
            new KlaerungMelden(WIDERSPRUCH_UEBERGANGEN, HOCH));
    assertThat(vorgang.zuordnungsende()).contains(LocalDate.of(2026, 11, 25));
    assertThat(vorgang.fristen()).containsEntry(SCHLUSSWERT, OFFEN);
  }

  @Test
  void spaeteBeendigungMitAnderemEndeMeldetBeides() {
    var vorgang =
        Lieferende.eroeffnen(
                anfrage(LocalDate.of(2026, 11, 23), Optional.of(LocalDate.of(2027, 3, 31))),
                RECHNER)
            .vorgang();
    vorgang.anwenden(new AntwortVersendet(Instant.parse("2026-11-23T16:00:00Z")), RECHNER);
    vorgang.anwenden(new BeendigungsfristAbgelaufen(), RECHNER);

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 12, 1)), RECHNER);

    assertThat(schritt.aktionen())
        .contains(
            new KlaerungMelden(ZUORDNUNGSENDE_UNZULAESSIG, HOCH),
            new KlaerungMelden(WIDERSPRUCH_UEBERGANGEN, HOCH));
  }

  @Test
  void schlusswertfristRichtetSichNachDerMesstechnik() {
    var anfrage =
        new Beendigungsanfrage(
            Instant.parse("2026-11-23T14:00:00Z"),
            LocalDate.of(2026, 11, 23),
            LocalDate.of(2026, 11, 25),
            Optional.empty(),
            Messtechnik.KME_MME);
    var vorgang = Lieferende.eroeffnen(anfrage, RECHNER).vorgang();

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 11, 25)), RECHNER);

    assertThat(schritt.aktionen())
        .contains(
            new FristSetzen(
                SCHLUSSWERT,
                new Faellig(
                    Instant.parse("2026-12-23T23:00:00Z"),
                    Optional.of(Instant.parse("2026-12-22T23:00:00Z")))));
  }

  @Test
  void fehlendesKalenderjahrLaesstDieAntwortTrotzdemRaus() {
    var vorgang =
        Lieferende.eroeffnen(anfrage(LocalDate.of(2027, 12, 30), Optional.empty()), RECHNER);

    assertThat(vorgang.aktionen())
        .containsExactly(
            new BeendigungsantwortSenden(),
            new FristSetzen(ANTWORT_LFA, new KalenderLuecke(Year.of(2028))),
            new FristSetzen(BEENDIGUNG, new KalenderLuecke(Year.of(2028))),
            new KlaerungMelden(KALENDERJAHR_FEHLT, HOCH));
    assertThat(vorgang.vorgang().fristen())
        .isEqualTo(Map.of(ANTWORT_LFA, NICHT_BERECHENBAR, BEENDIGUNG, NICHT_BERECHENBAR));
    assertThat(vorgang.vorgang().entscheidung()).isInstanceOf(Zustimmung.class);

    var schritt =
        vorgang
            .vorgang()
            .anwenden(new AntwortVersendet(Instant.parse("2027-12-30T10:00:00Z")), RECHNER);

    assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ZUGESTIMMT);
  }

  @Test
  void wiederhergestellterVorgangLaeuftWeiter() {
    var anfrage = anfrage(LocalDate.of(2026, 11, 23), Optional.empty());
    var vorgang =
        new Lieferende(
            Lieferendestatus.ENDE_ANGEKUENDIGT,
            4,
            Map.of(
                ANTWORT_LFA, ERLEDIGT, APERAK, ERLEDIGT, BEENDIGUNG, ERLEDIGT, SCHLUSSWERT, OFFEN),
            anfrage,
            Beendigungsentscheidung.treffen(anfrage, RECHNER),
            Optional.of(LocalDate.of(2026, 11, 25)),
            true);

    var schritt = vorgang.anwenden(new BeendigungEingegangen(LocalDate.of(2026, 11, 25)), RECHNER);

    assertThat(schritt.nummer()).isEqualTo(5);
    assertThat(schritt.aktionen()).isEmpty();
    assertThat(vorgang.status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
  }

  private static Beendigungsanfrage anfrage(LocalDate uet, Optional<LocalDate> vertragsbindungBis) {
    return new Beendigungsanfrage(
        uet.atStartOfDay(ZoneId.of("Europe/Berlin")).plusHours(15).toInstant(),
        uet,
        uet.plusDays(2),
        vertragsbindungBis,
        Messtechnik.IMS);
  }
}
