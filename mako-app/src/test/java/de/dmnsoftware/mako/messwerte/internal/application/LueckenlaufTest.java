package de.dmnsoftware.mako.messwerte.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.messwerte.Testuhr;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzgrenzen;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzverfahren;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwertbildung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungskopf;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LueckenlaufTest {

  private static final Instant JETZT = LieferungsverarbeitungTest.JETZT;
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  private final Testlager lager = new Testlager();
  private final List<Object> ereignisse = new ArrayList<>();
  private final Lueckenlauf lueckenlauf =
      new Lueckenlauf(
          lager,
          lager,
          lager,
          lager,
          lager,
          new Ersatzwertbildung(new Ersatzgrenzen(8, Duration.ofDays(7))),
          LieferungsverarbeitungTest.REGELN,
          ereignisse::add,
          new Testuhr(JETZT));
  private final Testkennungen kennungen = new Testkennungen(12);
  private final String mandant = kennungen.codenummer().id();
  private final String malo = kennungen.malo().id();
  private final String absender = kennungen.codenummer().id();
  private final Zeitreihe zeitreihe =
      lager
          .anlegen(
              List.of(
                  new NeueZeitreihe(
                      new Zeitreihenschluessel(
                          mandant, Messwertart.LASTGANG, malo, "1-1:1.29.0", ""),
                      "KWH")),
              JETZT)
          .getFirst();

  @Test
  void ohneSperreBleibtDerMandantUnberuehrt() {
    liefern(TAG, "1", "1");
    liefern(TAG.plus(Duration.ofHours(1)), "1");
    lager.sperreFrei = false;

    assertThat(lueckenlauf.fuerMandant(mandant)).isFalse();
    assertThat(lager.befunde).isEmpty();
  }

  @Test
  void kurzeLueckeWirdGemeldetUndInterpoliert() {
    liefern(TAG, "1.00", "1.00", "1.00", "1.00");
    liefern(TAG.plus(Duration.ofMinutes(90)), "2.50");

    assertThat(lueckenlauf.fuerMandant(mandant)).isTrue();

    assertThat(ereignisse)
        .singleElement()
        .isEqualTo(
            new MesswertUnplausibel(
                ((MesswertUnplausibel) ereignisse.getFirst()).ereignis(),
                mandant,
                lager.befunde.getFirst().id,
                Optional.empty(),
                malo,
                "1-1:1.29.0",
                Plausibilitaetsregel.LUECKE,
                TAG.plus(Duration.ofHours(1)),
                TAG.plus(Duration.ofMinutes(90)),
                2,
                JETZT,
                false));
    assertThat(lager.ersatzwerte.values())
        .containsExactly(
            new Ersatzwert(
                TAG.plus(Duration.ofHours(1)),
                new BigDecimal("1.50"),
                Ersatzverfahren.INTERPOLATION),
            new Ersatzwert(
                TAG.plus(Duration.ofMinutes(75)),
                new BigDecimal("2.00"),
                Ersatzverfahren.INTERPOLATION));
  }

  @Test
  void wiederholterLaufMeldetNichtsNeuesUndSchliesstDieGefuellteLuecke() {
    liefern(TAG, "1");
    liefern(TAG.plus(Duration.ofMinutes(30)), "1");
    lueckenlauf.fuerMandant(mandant);
    lueckenlauf.fuerMandant(mandant);

    assertThat(ereignisse).hasSize(1);

    liefern(TAG.plus(Duration.ofMinutes(15)), "1");
    lueckenlauf.fuerMandant(mandant);

    assertThat(ereignisse).hasSize(2);
    assertThat(ereignisse.getLast())
        .isInstanceOfSatisfying(
            MesswertUnplausibel.class,
            geschlossen -> {
              assertThat(geschlossen.geschlossen()).isTrue();
              assertThat(geschlossen.befund()).isEqualTo(lager.befunde.getFirst().id);
              assertThat(geschlossen.beginn()).isEqualTo(TAG.plus(Duration.ofMinutes(15)));
              assertThat(geschlossen.ende()).isEqualTo(TAG.plus(Duration.ofMinutes(30)));
              assertThat(geschlossen.anzahl()).isOne();
              assertThat(geschlossen.meldepunkt()).isEqualTo(malo);
            });
    assertThat(lager.offeneBefunde()).isEmpty();
    assertThat(lager.befunde.getFirst().geschlossenUm).isEqualTo(JETZT);
  }

  @Test
  void lieferungenAusserhalbDesFenstersZaehlenNicht() {
    var alt = JETZT.minus(Duration.ofDays(41));
    liefern(alt, "1");
    liefern(alt.plus(Duration.ofHours(1)), "1");

    lueckenlauf.fuerMandant(mandant);

    assertThat(lager.befunde).isEmpty();
  }

  @Test
  void langeLueckeNimmtDenVergleichstagSehrLangeBleibtOhneErsatz() {
    var vorwoche = new ArrayList<String>();
    for (int i = 0; i < 7 * 96 + 8; i++) {
      vorwoche.add(Integer.toString(i % 96));
    }
    liefern(TAG.minus(Duration.ofDays(7)), vorwoche.toArray(String[]::new));
    liefern(TAG.plus(Duration.ofHours(6)), "7");
    liefern(TAG.plus(Duration.ofDays(9)), "7");

    lueckenlauf.fuerMandant(mandant);

    assertThat(lager.befunde).hasSize(2);
    assertThat(lager.ersatzwerte.values())
        .hasSize(16)
        .allMatch(wert -> wert.verfahren() == Ersatzverfahren.VERGLEICHSTAG);
    assertThat(lager.ersatzwerte.values().iterator().next().wert()).isEqualByComparingTo("8");
  }

  private void liefern(Instant beginn, String... mengen) {
    var lieferung =
        lager
            .anlegen(
                new NeueLieferung(
                    new Lieferungskopf(
                        mandant,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "13025",
                        absender,
                        UUID.randomUUID().toString(),
                        JETZT),
                    Optional.of(malo),
                    "LASTGANG",
                    "IMPORTIERT",
                    Optional.empty(),
                    "0".repeat(64),
                    JETZT))
            .orElseThrow();
    var werte = new ArrayList<Viertelstundenwert>();
    for (int i = 0; i < mengen.length; i++) {
      werte.add(
          new Viertelstundenwert(
              beginn.plus(VIERTELSTUNDE.multipliedBy(i)),
              Messwertstatus.WAHR,
              new BigDecimal(mengen[i]),
              List.of()));
    }
    lager.anhaengen(zeitreihe, lieferung, JETZT, werte);
    lager.zuordnen(
        List.of(
            new Abschnitt(
                mandant,
                lieferung,
                zeitreihe.id(),
                new Zeitraum(beginn, beginn.plus(VIERTELSTUNDE.multipliedBy(mengen.length))),
                mengen.length)));
  }
}
