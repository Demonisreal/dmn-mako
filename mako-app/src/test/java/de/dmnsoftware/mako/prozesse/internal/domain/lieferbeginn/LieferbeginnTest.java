package de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.ANTWORT_NB;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.APERAK;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.VERSAND;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.ABGELAUFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.ERLEDIGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.NICHT_BERECHENBAR;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.OFFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANMELDUNG_ABGELEHNT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANTWORT_NACH_FRIST;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANTWORT_NB_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.KALENDERJAHR_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.VERSAND_HAENGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUORDNUNGSBEGINN_ABWEICHEND;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.HOCH;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.NORMAL;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Abgelehnt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.AntwortfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Bestaetigt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.VersandfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Versendet;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.AnmeldungSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristErledigen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangAbschliessen;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LieferbeginnTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  private static final Instant ANGELEGT_UM = Instant.parse("2026-11-23T08:00:00Z");

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  @Test
  void anlegenSendetDieAnmeldungUndWartetAufDenVersand() {
    var eroeffnung = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER);

    assertThat(eroeffnung.aktionen())
        .containsExactly(
            new AnmeldungSenden(),
            new FristSetzen(
                VERSAND, new Faellig(Instant.parse("2026-11-23T08:15:00Z"), Optional.empty())));
    assertThat(eroeffnung.vorgang().status()).isEqualTo(Lieferbeginnstatus.ANGELEGT);
    assertThat(eroeffnung.vorgang().schrittnummer()).isZero();
    assertThat(eroeffnung.vorgang().fristen()).isEqualTo(Map.of(VERSAND, OFFEN));
  }

  @Test
  void versandSetztDieFristenAbDemUez() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();

    var schritt = vorgang.anwenden(new Versendet(Instant.parse("2026-11-23T08:02:00Z")), RECHNER);

    assertThat(schritt.nummer()).isOne();
    assertThat(schritt.aktionen())
        .containsExactly(
            new FristErledigen(VERSAND),
            new FristSetzen(
                APERAK,
                new Faellig(
                    Instant.parse("2026-11-23T08:47:00Z"),
                    Optional.of(Instant.parse("2026-11-23T08:32:00Z")))),
            new FristSetzen(
                ANTWORT_NB,
                new Faellig(
                    Instant.parse("2026-11-24T10:00:00Z"),
                    Optional.of(Instant.parse("2026-11-24T09:00:00Z")))));
  }

  @Test
  void aperakVorDerVersandmeldungSetztDieAntwortfristBeimVersand() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Anerkannt(), RECHNER);

    var schritt = vorgang.anwenden(new Versendet(Instant.parse("2026-11-23T08:02:00Z")), RECHNER);

    assertThat(schritt.aktionen())
        .containsExactly(
            new FristErledigen(VERSAND),
            new FristSetzen(
                ANTWORT_NB,
                new Faellig(
                    Instant.parse("2026-11-24T10:00:00Z"),
                    Optional.of(Instant.parse("2026-11-24T09:00:00Z")))));
    assertThat(vorgang.fristen()).containsEntry(ANTWORT_NB, OFFEN);
  }

  @Test
  void aperakOhneVersandmeldungLaesstDieVersandfristLaufen() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Anerkannt(), RECHNER);

    var ablauf = vorgang.anwenden(new VersandfristAbgelaufen(), RECHNER);

    assertThat(ablauf.aktionen()).containsExactly(new KlaerungMelden(VERSAND_HAENGT));
    assertThat(vorgang.status()).isEqualTo(Lieferbeginnstatus.ANERKANNT);
  }

  @Test
  void bestaetigungNachDerFristGiltUndWirdVermerkt() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Versendet(ANGELEGT_UM), RECHNER);
    vorgang.anwenden(new Anerkannt(), RECHNER);
    var ablauf = vorgang.anwenden(new AntwortfristAbgelaufen(), RECHNER);

    var schritt = vorgang.anwenden(new Bestaetigt(BEGINN), RECHNER);

    assertThat(ablauf.aktionen()).containsExactly(new KlaerungMelden(ANTWORT_NB_FEHLT));
    assertThat(schritt.nach()).isEqualTo(Lieferbeginnstatus.ZUGEORDNET);
    assertThat(schritt.aktionen())
        .containsExactly(
            new BelieferungAnlegen(BEGINN),
            new KlaerungMelden(ANTWORT_NACH_FRIST),
            new VorgangAbschliessen());
    assertThat(vorgang.fristen()).containsEntry(ANTWORT_NB, ABGELAUFEN);
  }

  @Test
  void ablehnungNachDerFristWirdEbenfallsVermerkt() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Versendet(ANGELEGT_UM), RECHNER);
    vorgang.anwenden(new AntwortfristAbgelaufen(), RECHNER);

    var schritt = vorgang.anwenden(new Abgelehnt(), RECHNER);

    assertThat(schritt.aktionen())
        .contains(new KlaerungMelden(ANMELDUNG_ABGELEHNT), new KlaerungMelden(ANTWORT_NACH_FRIST));
  }

  @Test
  void abweichenderBeginnGiltUndWirdGeklaert() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Versendet(ANGELEGT_UM), RECHNER);

    var schritt = vorgang.anwenden(new Bestaetigt(LocalDate.of(2026, 12, 1)), RECHNER);

    assertThat(schritt.nach()).isEqualTo(Lieferbeginnstatus.ZUGEORDNET);
    assertThat(schritt.aktionen())
        .containsSubsequence(
            new BelieferungAnlegen(LocalDate.of(2026, 12, 1)),
            new KlaerungMelden(ZUORDNUNGSBEGINN_ABWEICHEND, NORMAL),
            new VorgangAbschliessen());
  }

  @Test
  void gleicherBeginnBrauchtKeineKlaerung() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Versendet(ANGELEGT_UM), RECHNER);

    var schritt = vorgang.anwenden(new Bestaetigt(BEGINN), RECHNER);

    assertThat(schritt.aktionen()).noneMatch(KlaerungMelden.class::isInstance);
  }

  @Test
  void abweichenderBeginnNachDerFristErgibtBeideKlaerungen() {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    vorgang.anwenden(new Versendet(ANGELEGT_UM), RECHNER);
    vorgang.anwenden(new AntwortfristAbgelaufen(), RECHNER);

    var schritt = vorgang.anwenden(new Bestaetigt(LocalDate.of(2026, 11, 26)), RECHNER);

    assertThat(schritt.aktionen())
        .containsExactly(
            new FristErledigen(APERAK),
            new BelieferungAnlegen(LocalDate.of(2026, 11, 26)),
            new KlaerungMelden(ZUORDNUNGSBEGINN_ABWEICHEND),
            new KlaerungMelden(ANTWORT_NACH_FRIST),
            new VorgangAbschliessen());
  }

  @Test
  void fehlendesKalenderjahrMachtDieAntwortfristNichtBerechenbar() {
    var angelegt = Instant.parse("2027-12-30T12:00:00Z");
    var vorgang = Lieferbeginn.anlegen(LocalDate.of(2028, 1, 5), angelegt, RECHNER).vorgang();

    var schritt = vorgang.anwenden(new Versendet(angelegt), RECHNER);
    var stand = vorgang.fristen();
    var bestaetigt = vorgang.anwenden(new Bestaetigt(LocalDate.of(2028, 1, 5)), RECHNER);

    assertThat(schritt.aktionen())
        .contains(
            new FristSetzen(ANTWORT_NB, new KalenderLuecke(Year.of(2028))),
            new KlaerungMelden(KALENDERJAHR_FEHLT, HOCH));
    assertThat(stand).containsEntry(ANTWORT_NB, NICHT_BERECHENBAR);
    assertThat(bestaetigt.aktionen()).contains(new FristErledigen(ANTWORT_NB));
    assertThat(vorgang.fristen()).containsEntry(ANTWORT_NB, ERLEDIGT);
  }

  @Test
  void wiederhergestellterVorgangLaeuftWeiter() {
    var vorgang =
        new Lieferbeginn(
            Lieferbeginnstatus.ANERKANNT,
            3,
            Map.of(VERSAND, ERLEDIGT, APERAK, ERLEDIGT, ANTWORT_NB, OFFEN),
            BEGINN);

    var schritt = vorgang.anwenden(new Bestaetigt(LocalDate.of(2026, 11, 25)), RECHNER);

    assertThat(schritt.nummer()).isEqualTo(4);
    assertThat(schritt.von()).isEqualTo(Lieferbeginnstatus.ANERKANNT);
    assertThat(vorgang.status()).isEqualTo(Lieferbeginnstatus.ZUGEORDNET);
    assertThat(vorgang.fristen()).containsEntry(ANTWORT_NB, ERLEDIGT);
  }
}
