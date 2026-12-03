package de.dmnsoftware.mako.wechsel;

import static de.dmnsoftware.mako.wechsel.Marktsimulator.arten;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.Lokation;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

@MitMarktsimulator
class SimulatorFehlerIT {

  private static final Instant UEBERTRAGUNG = Instant.parse("2026-11-03T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 6);
  private static final Testkennungen KENNUNGEN = new Testkennungen(67);
  private static final MaloId MALO = KENNUNGEN.malo();
  private static final Lokation BELIEFERT =
      new Lokation(MALO, KENNUNGEN.melo(), LocalDate.of(2025, 1, 1), Optional.empty());
  private static final MaloId ANGEMELDET = KENNUNGEN.malo();
  private static final MeloId MESSLOKATION = KENNUNGEN.melo();
  private static final MarktpartnerId ALTLIEFERANT = KENNUNGEN.codenummer();
  private static final Instant FIKTION = Instant.parse("2026-11-04T08:01:00Z");
  private static final Instant NACH_ANTWORTFRIST = Instant.parse("2026-11-04T10:01:00Z");

  private final Lieferantenwechselumgebung umgebung;

  @Autowired
  SimulatorFehlerIT(Lieferantenwechselumgebung umgebung) {
    this.umgebung = umgebung;
  }

  @Test
  void ohneAperakAufUnsereAntwortLaeuftDieFristAb() {
    var markt = umgebung.starten(UEBERTRAGUNG, BELIEFERT);
    markt.verhalten().umschalten(Aperakmodus.SCHWEIGEN);
    markt.fremdanmeldung(MALO, BEGINN);
    umgebung.abholen();
    umgebung.warteAuf(MALO, "ZUGESTIMMT");

    assertThat(arten(markt.takt())).containsExactly("UTILMD");
    umgebung.abholen();
    var angekuendigt = umgebung.warteAuf(MALO, "ENDE_ANGEKUENDIGT");

    umgebung.uhr().stellen(UEBERTRAGUNG.plus(Duration.ofMinutes(46)));
    umgebung.fristenlauf();

    assertThat(umgebung.warteAufKlaerfall("APERAK_FEHLT").bezug()).isEqualTo(angekuendigt.id());
    assertThat(umgebung.fristen(angekuendigt.id())).containsEntry("APERAK", "ABGELAUFEN");
    assertThat(umgebung.lieferende(MALO).orElseThrow().status()).isEqualTo("ENDE_ANGEKUENDIGT");
  }

  @Test
  void verspaeteteBeendigungKommtNachDerFristUndGiltTrotzdem() {
    var markt = umgebung.starten(UEBERTRAGUNG, BELIEFERT);
    markt.verhalten().umschalten(new Antwortmodus.Verspaetet(Duration.ofHours(2)));
    markt.fremdanmeldung(MALO, BEGINN);
    umgebung.abholen();
    var zugestimmt = umgebung.warteAuf(MALO, "ZUGESTIMMT");

    assertThat(arten(markt.takt())).containsExactly("APERAK");
    umgebung.abholen();
    umgebung.warteAufQuittung(MALO);

    umgebung.uhr().stellen(Instant.parse("2026-11-04T11:30:00Z"));
    umgebung.fristenlauf();
    assertThat(umgebung.warteAufKlaerfall("BEENDIGUNG_FEHLT").bezug()).isEqualTo(zugestimmt.id());
    assertThat(umgebung.lieferende(MALO).orElseThrow().status()).isEqualTo("ZUGESTIMMT");

    umgebung.uhr().stellen(Instant.parse("2026-11-04T12:01:00Z"));
    assertThat(arten(markt.takt())).containsExactly("UTILMD");
    umgebung.abholen();

    assertThat(umgebung.warteAuf(MALO, "ENDE_ANGEKUENDIGT").ende()).contains(BEGINN);
    assertThat(umgebung.belieferungsende(MALO)).contains(BEGINN);
  }

  @ParameterizedTest
  @EnumSource(Ablehnungscode.class)
  void ablehnungDesNetzbetreibersEndetImKlaerfall(Ablehnungscode code) {
    var markt = frei();
    markt.verhalten().umschalten(new Antwortmodus.Ablehnen(code));
    var vorgang = angemeldet();

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();

    umgebung.warteAuf(vorgang, "ABGELEHNT");
    assertKlaerfall("ANMELDUNG_ABGELEHNT", vorgang, code.name());
  }

  @Test
  void widerspruchDesAltlieferantenKommtAlsA50() {
    var markt = belegt();
    markt.verhalten().umschalten(Altlieferantmodus.WIDERSPRECHEN);
    var vorgang = angemeldet();

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD", "UTILMD");
    umgebung.abholen();

    umgebung.warteAuf(vorgang, "ABGELEHNT");
    assertKlaerfall("ANMELDUNG_ABGELEHNT", vorgang, "A50");
  }

  @Test
  void schweigenderAltlieferantGiltUmNeunUhrAlsZustimmung() {
    var markt = belegt();
    markt.verhalten().umschalten(Altlieferantmodus.SCHWEIGEN);
    var vorgang = angemeldet();

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();
    umgebung.warteAuf(vorgang, "ANERKANNT");

    umgebung.uhr().stellen(FIKTION);
    assertThat(arten(markt.takt())).containsExactly("UTILMD");
    umgebung.abholen();

    umgebung.warteAuf(vorgang, "ZUGEORDNET");
    assertThat(umgebung.klaerfaelle()).filteredOn(fall -> fall.bezug().equals(vorgang)).isEmpty();
  }

  @Test
  void abgewieseneAnmeldungEndetMitZ14() {
    var markt = frei();
    markt.verhalten().umschalten(Aperakmodus.ABWEISEN);
    var vorgang = angemeldet();

    assertThat(arten(markt.takt())).containsExactly("APERAK");
    umgebung.abholen();

    umgebung.warteAuf(vorgang, "ABGEWIESEN");
    assertKlaerfall("ANMELDUNG_ABGEWIESEN", vorgang, "Z14");
  }

  @Test
  void ohneAperakAufUnsereAnmeldungLaeuftDieFristAb() {
    var markt = frei();
    markt.verhalten().umschalten(Aperakmodus.SCHWEIGEN);
    markt.verhalten().umschalten(new Antwortmodus.Schweigen());
    var vorgang = angemeldet();

    assertThat(markt.takt()).isEmpty();
    umgebung.uhr().stellen(UEBERTRAGUNG.plus(Duration.ofMinutes(46)));
    umgebung.fristenlauf();

    assertThat(umgebung.warteAufKlaerfall("APERAK_FEHLT").bezug()).isEqualTo(vorgang);
    assertThat(umgebung.vorgang(vorgang).orElseThrow().status()).isEqualTo("GESENDET");
  }

  @Test
  void verspaeteteBestaetigungGiltNachDerFrist() {
    var markt = frei();
    markt.verhalten().umschalten(new Antwortmodus.Verspaetet(Duration.ofMinutes(30)));
    var vorgang = anerkannt(markt);

    umgebung.uhr().stellen(NACH_ANTWORTFRIST);
    umgebung.fristenlauf();
    assertThat(umgebung.warteAufKlaerfall("ANTWORT_NB_FEHLT").bezug()).isEqualTo(vorgang);
    assertThat(umgebung.vorgang(vorgang).orElseThrow().status()).isEqualTo("ANERKANNT");

    umgebung.uhr().stellen(Instant.parse("2026-11-04T10:31:00Z"));
    assertThat(arten(markt.takt())).containsExactly("UTILMD");
    umgebung.abholen();

    umgebung.warteAuf(vorgang, "ZUGEORDNET");
    assertThat(umgebung.warteAufKlaerfall("ANTWORT_NACH_FRIST").bezug()).isEqualTo(vorgang);
  }

  @Test
  void ohneAntwortDesNetzbetreibersLaeuftDieFristAb() {
    var markt = frei();
    markt.verhalten().umschalten(new Antwortmodus.Schweigen());
    var vorgang = anerkannt(markt);

    umgebung.uhr().stellen(NACH_ANTWORTFRIST);
    umgebung.fristenlauf();

    assertThat(umgebung.warteAufKlaerfall("ANTWORT_NB_FEHLT").bezug()).isEqualTo(vorgang);
    assertThat(umgebung.vorgang(vorgang).orElseThrow().status()).isEqualTo("ANERKANNT");
  }

  @ParameterizedTest
  @CsvSource({
    "SYNTAX, CONTRL, , SYNTAXFEHLER",
    "AHB, APERAK_313, Z29, AHB_FEHLER",
    "FREMDE_REFERENZ, APERAK_313, Z33, ZUORDNUNG_FEHLGESCHLAGEN"
  })
  void kaputteAntwortWirdAbgewiesenUndDieFristLaeuftAb(
      Kaputtart art, String antwortart, String fehlercode, String ursache) {
    var markt = frei();
    markt.verhalten().umschalten(new Antwortmodus.Kaputt(art));
    var vorgang = angemeldet();

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();

    var antwort = umgebung.warteAufAntwort("UTILMD", antwortart);
    if (fehlercode != null) {
      assertThat(antwort.fehlercodes()).contains(fehlercode);
    }
    assertThat(umgebung.warteAufKlaerfall(ursache).bezugsart()).isNotEqualTo("VORGANG");
    umgebung.warteAuf(vorgang, "ANERKANNT");

    umgebung.uhr().stellen(NACH_ANTWORTFRIST);
    umgebung.fristenlauf();

    assertThat(umgebung.warteAufKlaerfall("ANTWORT_NB_FEHLT").bezug()).isEqualTo(vorgang);
    assertThat(umgebung.vorgang(vorgang).orElseThrow().status()).isEqualTo("ANERKANNT");
  }

  private Marktsimulator frei() {
    return umgebung.startenZurAnmeldung(UEBERTRAGUNG, ANGEMELDET, MESSLOKATION, Optional.empty());
  }

  private Marktsimulator belegt() {
    return umgebung.startenZurAnmeldung(
        UEBERTRAGUNG, ANGEMELDET, MESSLOKATION, Optional.of(ALTLIEFERANT));
  }

  private UUID angemeldet() {
    var vorgang = umgebung.anmelden(ANGEMELDET, BEGINN);
    umgebung.warteAuf(vorgang, "GESENDET");
    return vorgang;
  }

  private UUID anerkannt(Marktsimulator markt) {
    var vorgang = angemeldet();
    assertThat(arten(markt.takt())).containsExactly("APERAK");
    umgebung.abholen();
    umgebung.warteAuf(vorgang, "ANERKANNT");
    return vorgang;
  }

  private void assertKlaerfall(String ursache, UUID vorgang, String code) {
    assertThat(umgebung.warteAufKlaerfall(ursache))
        .satisfies(klaerfall -> {
          assertThat(klaerfall.bezug()).isEqualTo(vorgang);
          assertThat(klaerfall.code()).contains(code);
        });
  }
}
