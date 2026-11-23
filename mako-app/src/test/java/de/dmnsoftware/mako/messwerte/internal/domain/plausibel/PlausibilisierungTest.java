package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.AUSREISSER;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.NEGATIV;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.RUECKLAUF;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.VERBRAUCHSSPRUNG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlausibilisierungTest {

  static final Schwellen SCHWELLEN =
      new Schwellen(BigDecimal.TEN, BigDecimal.TWO, 8, new BigDecimal("5"), new BigDecimal("30"));
  private static final Instant BEGINN = Instant.parse("2026-11-21T23:00:00Z");

  private final Plausibilisierung plausibilisierung = new Plausibilisierung(SCHWELLEN);

  @Test
  void nullIstNichtNegativ() {
    assertThat(plausibilisierung.lastgang(1, lastgang("0", "0.000", "1"))).isEmpty();
  }

  @Test
  void negativeWerteErgebenEinenBefundUeberDenBereich() {
    var befunde = plausibilisierung.lastgang(4, lastgang("1", "-0.001", "2", "-3", "1"));

    assertThat(befunde)
        .singleElement()
        .satisfies(befund -> {
          assertThat(befund.regel()).isEqualTo(NEGATIV);
          assertThat(befund.beginn()).isEqualTo(BEGINN.plusSeconds(900));
          assertThat(befund.ende()).isEqualTo(BEGINN.plusSeconds(3600));
          assertThat(befund.anzahl()).isEqualTo(2);
          assertThat(befund.details()).containsEntry("kleinsterWert", "-3");
          assertThat(befund.lieferungen()).containsExactly(4L);
        });
  }

  @Test
  void ausreisserErstAbAchtWerten() {
    assertThat(plausibilisierung.lastgang(1, lastgang("1", "1", "1", "1", "1", "1", "50")))
        .isEmpty();
    assertThat(plausibilisierung.lastgang(1, lastgang("1", "1", "1", "1", "1", "1", "1", "50")))
        .extracting(Befund::regel)
        .containsExactly(AUSREISSER);
  }

  @ParameterizedTest(name = "Median {0}, Wert {1}: {2}")
  @CsvSource({
    "1.0, 10.0, false",
    "1.0, 10.001, true",
    "0.1, 1.001, false",
    "0.1, 2.100, false",
    "0.1, 2.101, true",
    "0, 2.001, true",
    "0, 2, false"
  })
  void ausreisserBrauchtFaktorUndAbstand(String median, String wert, boolean ausreisser) {
    var werte = new ArrayList<String>();
    for (int i = 0; i < 8; i++) {
      werte.add(median);
    }
    werte.add(wert);

    assertThat(plausibilisierung.lastgang(1, lastgang(werte.toArray(String[]::new))))
        .extracting(Befund::regel)
        .containsExactlyElementsOf(ausreisser ? List.of(AUSREISSER) : List.of());
  }

  @Test
  void ausreisserNenntMedianUndStaerkstenWert() {
    var befund =
        plausibilisierung
            .lastgang(9, lastgang("1", "2", "1", "40", "2", "1", "2", "1", "60", "2"))
            .getFirst();

    assertThat(befund.anzahl()).isEqualTo(2);
    assertThat(befund.beginn()).isEqualTo(BEGINN.plusSeconds(3 * 900));
    assertThat(befund.ende()).isEqualTo(BEGINN.plusSeconds(9 * 900));
    assertThat(befund.details())
        .containsEntry("median", "2")
        .containsEntry("staerksterWert", "60")
        .containsEntry("staerksterBeginn", BEGINN.plusSeconds(8 * 900).toString());
  }

  @Test
  void medianBeiUngeraderUndGeraderAnzahl() {
    assertThat(Ausreisser.median(zahlen("1", "2", "9"))).isEqualByComparingTo("2");
    assertThat(Ausreisser.median(zahlen("1", "2", "3", "9"))).isEqualByComparingTo("2.5");
    assertThat(Ausreisser.median(zahlen("-3", "-1"))).isEqualByComparingTo("-2");
  }

  @Test
  void negativeEnergiemengeNurAnDerMarktlokationOhneKorrektur() {
    var negativ = energiemenge("-1.5");

    assertThat(plausibilisierung.energiemenge(3, negativ, true, false))
        .extracting(Befund::regel, Befund::anzahl)
        .containsExactly(tuple(NEGATIV, 1));
    assertThat(plausibilisierung.energiemenge(3, negativ, false, false)).isEmpty();
    assertThat(plausibilisierung.energiemenge(3, negativ, true, true)).isEmpty();
    assertThat(plausibilisierung.energiemenge(3, energiemenge("0"), true, false)).isEmpty();
  }

  @Test
  void ruecklaufGegenDenVorwert() {
    var vorwert = new Vorwert(11, stand("2026-11-01T23:00:00Z", "1000"));

    assertThat(
            plausibilisierung.zaehlerstand(
                12, stand("2026-11-21T23:00:00Z", "999.9"), List.of(vorwert)))
        .singleElement()
        .satisfies(befund -> {
          assertThat(befund.regel()).isEqualTo(RUECKLAUF);
          assertThat(befund.beginn()).isEqualTo(Instant.parse("2026-11-01T23:00:00Z"));
          assertThat(befund.ende()).isEqualTo(Instant.parse("2026-11-21T23:00:00Z"));
          assertThat(befund.lieferungen()).containsExactly(12L, 11L);
        });
    assertThat(
            plausibilisierung.zaehlerstand(
                12, stand("2026-11-21T23:00:00Z", "1000"), List.of(vorwert)))
        .isEmpty();
    assertThat(plausibilisierung.zaehlerstand(12, stand("2026-11-21T23:00:00Z", "5"), List.of()))
        .isEmpty();
  }

  @Test
  void ruecklaufMitUeberlaufHinweisOderAenderungszeitpunktIstErklaert() {
    var vorwert = new Vorwert(11, stand("2026-11-01T23:00:00Z", "99990"));
    var ueberlauf =
        new Zaehlerstand(
            Instant.parse("2026-11-21T23:00:00Z"),
            Messwertstatus.WAHR,
            new BigDecimal("12"),
            Optional.empty(),
            Optional.empty(),
            List.of(new Zusatzangabe(Instant.parse("2026-11-21T23:00:00Z"), "Z33", "Z85")));
    var leerstand =
        new Zaehlerstand(
            ueberlauf.zeitpunkt(),
            Messwertstatus.WAHR,
            new BigDecimal("12"),
            Optional.empty(),
            Optional.empty(),
            List.of(new Zusatzangabe(ueberlauf.zeitpunkt(), "Z33", "Z84")));
    var geaendert =
        new Zaehlerstand(
            ueberlauf.zeitpunkt(),
            Messwertstatus.WAHR,
            new BigDecimal("12"),
            Optional.empty(),
            Optional.of(Instant.parse("2026-11-20T10:00:00Z")),
            List.of());

    assertThat(plausibilisierung.zaehlerstand(12, ueberlauf, List.of(vorwert))).isEmpty();
    assertThat(plausibilisierung.zaehlerstand(12, geaendert, List.of(vorwert))).isEmpty();
    assertThat(plausibilisierung.zaehlerstand(12, leerstand, List.of(vorwert)))
        .extracting(Befund::regel)
        .containsExactly(RUECKLAUF);
  }

  @ParameterizedTest(name = "neuer Stand {0}: {1}")
  @CsvSource({"1151, true", "1150, false", "1130.001, false"})
  void verbrauchssprungBrauchtFaktorUndAbstand(String neu, boolean sprung) {
    var vorwerte =
        List.of(
            new Vorwert(2, stand("2026-01-10T23:00:00Z", "1100")),
            new Vorwert(1, stand("2025-12-31T23:00:00Z", "1000")));

    var befunde = plausibilisierung.zaehlerstand(3, stand("2026-01-11T23:00:00Z", neu), vorwerte);

    assertThat(befunde)
        .extracting(Befund::regel)
        .containsExactlyElementsOf(sprung ? List.of(VERBRAUCHSSPRUNG) : List.of());
  }

  @ParameterizedTest(name = "neuer Stand {0}: {1}")
  @CsvSource({"1130, false", "1130.001, true"})
  void verbrauchssprungMindestensUmDenAbstand(String neu, boolean sprung) {
    var vorwerte =
        List.of(
            new Vorwert(2, stand("2026-01-10T23:00:00Z", "1100")),
            new Vorwert(1, stand("2025-12-31T23:00:00Z", "1090")));

    var befunde = plausibilisierung.zaehlerstand(3, stand("2026-01-11T23:00:00Z", neu), vorwerte);

    assertThat(befunde)
        .extracting(Befund::regel)
        .containsExactlyElementsOf(sprung ? List.of(VERBRAUCHSSPRUNG) : List.of());
  }

  @Test
  void verbrauchssprungNenntAlleBeteiligtenLieferungen() {
    var vorwerte =
        List.of(
            new Vorwert(2, stand("2026-01-10T23:00:00Z", "1100")),
            new Vorwert(1, stand("2025-12-31T23:00:00Z", "1000")));

    var befund =
        plausibilisierung
            .zaehlerstand(3, stand("2026-01-11T23:00:00Z", "1200"), vorwerte)
            .getFirst();

    assertThat(befund.lieferungen()).containsExactly(3L, 2L, 1L);
    assertThat(befund.details())
        .containsEntry("verbrauchJeTag", "100.000")
        .containsEntry("vorherJeTag", "10.000");
  }

  @Test
  void verbrauchssprungNurMitZweiVorwerten() {
    var vorwerte = List.of(new Vorwert(2, stand("2026-01-10T23:00:00Z", "1100")));

    assertThat(plausibilisierung.zaehlerstand(3, stand("2026-01-11T23:00:00Z", "9999"), vorwerte))
        .isEmpty();
  }

  @Test
  void tageZaehlenNachBerlinerKalendertagMindestensEiner() {
    assertThat(
            Verbrauchssprung.tage(
                Instant.parse("2026-03-28T23:00:00Z"), Instant.parse("2026-03-29T22:00:00Z")))
        .isEqualByComparingTo("1");
    assertThat(
            Verbrauchssprung.tage(
                Instant.parse("2026-11-21T23:00:00Z"), Instant.parse("2026-11-22T10:00:00Z")))
        .isEqualByComparingTo("1");
    assertThat(
            Verbrauchssprung.tage(
                Instant.parse("2026-11-21T22:59:00Z"), Instant.parse("2026-11-21T23:00:00Z")))
        .isEqualByComparingTo("1");
    assertThat(
            Verbrauchssprung.tage(
                Instant.parse("2025-12-31T23:00:00Z"), Instant.parse("2026-01-10T23:00:00Z")))
        .isEqualByComparingTo("10");
  }

  static List<Viertelstundenwert> lastgang(String... werte) {
    var lastgang = new ArrayList<Viertelstundenwert>();
    for (int i = 0; i < werte.length; i++) {
      lastgang.add(
          new Viertelstundenwert(
              BEGINN.plusSeconds(900L * i),
              Messwertstatus.WAHR,
              new BigDecimal(werte[i]),
              List.of()));
    }
    return lastgang;
  }

  private static List<BigDecimal> zahlen(String... werte) {
    return Stream.of(werte).map(BigDecimal::new).toList();
  }

  private static Energiemenge energiemenge(String wert) {
    return new Energiemenge(
        BEGINN,
        Instant.parse("2026-11-30T23:00:00Z"),
        Messwertstatus.WAHR,
        new BigDecimal(wert),
        List.of());
  }

  private static Zaehlerstand stand(String zeitpunkt, String wert) {
    return new Zaehlerstand(
        Instant.parse(zeitpunkt),
        Messwertstatus.WAHR,
        new BigDecimal(wert),
        Optional.empty(),
        Optional.empty(),
        List.of());
  }
}
