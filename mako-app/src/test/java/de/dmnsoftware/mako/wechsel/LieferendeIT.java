package de.dmnsoftware.mako.wechsel;

import static de.dmnsoftware.mako.wechsel.Marktsimulator.arten;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.Lokation;
import de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.Vorgangsstand;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@MitMarktsimulator
class LieferendeIT {

  private static final Instant UEBERTRAGUNG = Instant.parse("2026-11-03T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 6);
  private static final Testkennungen KENNUNGEN = new Testkennungen(61);
  private static final MaloId MALO = KENNUNGEN.malo();
  private static final Lokation BELIEFERT =
      new Lokation(MALO, KENNUNGEN.melo(), LocalDate.of(2025, 1, 1), Optional.empty());

  private final Lieferantenwechselumgebung umgebung;

  @Autowired
  LieferendeIT(Lieferantenwechselumgebung umgebung) {
    this.umgebung = umgebung;
  }

  @Test
  void zustimmungBeendetDieBelieferungZumAngefragtenBeginn() {
    var markt = umgebung.starten(UEBERTRAGUNG, BELIEFERT);

    var angekuendigt = bisEndeAngekuendigt(markt);

    assertThat(angekuendigt.entscheidung()).isEqualTo("A36");
    assertThat(angekuendigt.ende()).contains(BEGINN);
    assertThat(umgebung.belieferungsende(MALO)).contains(BEGINN);
    assertThat(umgebung.fristen(angekuendigt.id())).containsEntry("SCHLUSSWERT", "OFFEN");
  }

  @Test
  void vertragsbindungErgibtWiderspruchUndDieBelieferungBleibt() {
    var markt =
        umgebung.starten(
            UEBERTRAGUNG,
            new Lokation(
                MALO, BELIEFERT.melo(), BELIEFERT.seit(), Optional.of(LocalDate.of(2027, 6, 30))));
    markt.fremdanmeldung(MALO, BEGINN);
    umgebung.abholen();

    assertThat(umgebung.warteAuf(MALO, "WIDERSPROCHEN").entscheidung()).isEqualTo("A35");
    assertThat(arten(markt.takt())).containsExactly("APERAK");
    umgebung.abholen();
    umgebung.warteAufQuittung(MALO);

    umgebung.uhr().stellen(Instant.parse("2026-11-04T11:01:00Z"));
    umgebung.fristenlauf();

    var stand = umgebung.warteAuf(MALO, "BELIEFERUNG_BLEIBT");
    assertThat(stand.ende()).isEmpty();
    assertThat(umgebung.belieferungsende(MALO)).isEmpty();
    assertThat(umgebung.statusfolge(stand.id()))
        .containsExactly("WIDERSPROCHEN", "BELIEFERUNG_BLEIBT");
  }

  @Test
  void antwortNachNeunUhrGiltAlsZustimmungUndDie55037KommtTrotzdem() {
    var markt = umgebung.starten(UEBERTRAGUNG, BELIEFERT);
    markt.fremdanmeldung(MALO, BEGINN);

    umgebung.uhr().stellen(Instant.parse("2026-11-04T08:30:00Z"));
    umgebung.abholen();

    var fingiert = umgebung.warteAuf(MALO, "ZUSTIMMUNG_FINGIERT");
    assertThat(fingiert.entscheidung()).isEqualTo("A43");
    assertThat(umgebung.warteAufKlaerfall("ZUSTIMMUNG_FINGIERT"))
        .satisfies(klaerfall -> {
          assertThat(klaerfall.bezug()).isEqualTo(fingiert.id());
          assertThat(klaerfall.prioritaet()).isEqualTo("HOCH");
        });

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();

    var angekuendigt = umgebung.warteAuf(MALO, "ENDE_ANGEKUENDIGT");
    assertThat(angekuendigt.ende()).contains(BEGINN);
    assertThat(umgebung.belieferungsende(MALO)).contains(BEGINN);
    assertThat(umgebung.statusfolge(angekuendigt.id()))
        .containsExactly("ZUSTIMMUNG_FINGIERT", "ENDE_ANGEKUENDIGT");
  }

  @Test
  void schlusswertDesMessstellenbetreibersWirdMit312Beantwortet() {
    var markt = umgebung.starten(UEBERTRAGUNG, BELIEFERT);
    var angekuendigt = bisEndeAngekuendigt(markt);

    umgebung.uhr().stellen(Instant.parse("2026-11-06T06:00:00Z"));
    assertThat(arten(markt.takt())).containsExactly("MSCONS");
    umgebung.abholen();

    assertThat(umgebung.warteAufAntwort("MSCONS", "APERAK_312").ergebnis())
        .isEqualTo("VERARBEITBAR");
    assertThat(umgebung.lieferende(MALO).orElseThrow().status()).isEqualTo("ENDE_ANGEKUENDIGT");
    assertThat(umgebung.fristen(angekuendigt.id())).containsEntry("SCHLUSSWERT", "OFFEN");
  }

  private Vorgangsstand bisEndeAngekuendigt(Marktsimulator markt) {
    assertThat(arten(markt.fremdanmeldung(MALO, BEGINN))).containsExactly("UTILMD");
    umgebung.abholen();
    umgebung.warteAuf(MALO, "ZUGESTIMMT");

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();
    return umgebung.warteAuf(MALO, "ENDE_ANGEKUENDIGT");
  }
}
