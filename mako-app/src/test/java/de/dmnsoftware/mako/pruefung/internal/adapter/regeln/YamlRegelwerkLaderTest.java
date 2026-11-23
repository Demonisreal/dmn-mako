package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeitreihenregel;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class YamlRegelwerkLaderTest {

  private static final String PID = "UTILMD/55078.yaml";
  private static final String ZEIT = "gemeinsam/zeit.yaml";
  private static final String INTERVALLE = "gemeinsam/zeitintervalle.yaml";
  private static final String ZEITREIHEN = "gemeinsam/zeitreihen.yaml";

  @TempDir Path wurzel;

  static Stream<Arguments> kaputteRegeln() {
    return Stream.of(
        fall(
            "Code außerhalb des Wertevorrats",
            kopie -> kopie.ersetzeErstes(PID, "{c: \"E01\", op: X}", "{c: \"E99\", op: X}"),
            "UTILMD/55078.yaml: segmente[1].elemente[0].codes[0].c: Code E99 steht nicht im"
                + " Wertevorrat von DE1001 in 00004"),
        fall(
            "UNH-Kennung weicht von formatversion.yaml ab",
            kopie ->
                kopie
                    .ersetze("formatversion.yaml", "\"0057\": \"S2.2\"", "\"0057\": \"S2.3\"")
                    .ersetze("formatversion.yaml", "UTILMD:D:11A:UN:S2.2", "UTILMD:D:11A:UN:S2.3"),
            "UNH DE0057 [S2.2] passt nicht zu formatversion.yaml S2.3"),
        fall(
            "unbekannte Bedingung",
            kopie ->
                kopie.ersetze(
                    PID,
                    "wenn: \"[2061] ∧ ([477] ⊻ [478])\"}], q: \"94:6178\"",
                    "wenn: \"[9999]\"}], q: \"94:6178\""),
            "UTILMD/55078.yaml: gruppen[7].status[0].wenn: Bedingung [9999] unbekannt"),
        fall(
            "gemischte Operatoren ohne Klammern",
            kopie ->
                kopie.ersetze(
                    PID,
                    "wenn: \"[2061] ∧ ([477] ⊻ [478])\"}], q: \"94:6178\"",
                    "wenn: \"[2061] ∧ [477] ⊻ [478]\"}], q: \"94:6178\""),
            "gruppen[7].status[0].wenn: Verschiedene Operatoren ohne Klammern an Stelle 16"),
        fall(
            "Zeitbaustein enthält sich selbst",
            kopie ->
                kopie.ersetze(
                    "gemeinsam/zeit.yaml",
                    "ausdruck: \"([931] ∧ [932] [490]) ⊻ ([931] ∧ [933] [491])\"",
                    "ausdruck: \"[UB1] ∧ [931]\""),
            "gemeinsam/zeit.yaml: bedingungen.UB1.ausdruck: Zeitbaustein enthält einen Zeitbaustein"),
        fall(
            "Position eines Datenelements fehlt",
            kopie ->
                kopie.ersetzeErstes(
                    "UTILMD/struktur.yaml", "\"pos\": [1, 0]", "\"name_alt\": \"x\""),
            "UTILMD/struktur.yaml: segmente[0].elemente[0]: pos braucht [element, komponente]"),
        fall(
            "Grenze der Zeittabelle fehlt",
            kopie ->
                kopie.ersetze("gemeinsam/zeit.yaml", ", tabelle_bis: \"2032-10-31T01:00:00Z\"", ""),
            "gemeinsam/zeit.yaml: bedingungen.490.praedikat.zeitzone.tabelle_bis: Pflichtfeld fehlt"),
        fall(
            "Datei größer als 2 MiB",
            kopie ->
                kopie.schreibe("UTILMD/gross.yaml", "a: \"" + "x".repeat(2 * 1024 * 1024) + "\"\n"),
            "UTILMD/gross.yaml: größer als 2097152 Bytes"),
        fall(
            "doppelter Schlüssel",
            kopie -> kopie.schreibe("gemeinsam/doppelt.yaml", "a: 1\na: 2\n"),
            "gemeinsam/doppelt.yaml: kein gültiges YAML"),
        fall(
            "YAML-Alias",
            kopie -> kopie.schreibe("gemeinsam/alias.yaml", "a: &anker [1, 2]\nb: *anker\n"),
            "gemeinsam/alias.yaml: kein gültiges YAML"),
        fall(
            "Zeilenzahl weicht ab",
            kopie -> kopie.ersetze(PID, "zeilenzahl: 161", "zeilenzahl: 160"),
            "UTILMD/55078.yaml: zeilenzahl: 160 angegeben, 161 gelesen"),
        fall(
            "Qualifier nicht in der MIG",
            kopie -> kopie.ersetze(PID, "kennung: \"BGM+E01\"", "kennung: \"BGM+Z99\""),
            "segmente[1].segment.kennung: Qualifier Z99 steht nicht in der MIG zu 00004"),
        fall(
            "Segment nicht in der Struktur",
            kopie ->
                kopie.ersetze(PID, "{nr: \"00004\", tag: \"BGM\"", "{nr: \"09999\", tag: \"BGM\""),
            "segmente[1].segment.nr: Segment 09999 steht nicht in struktur.yaml"),
        fall(
            "PID ohne Schablone laut Liste",
            kopie ->
                kopie.ersetzeNach(
                    "pruefidentifikatoren.yaml",
                    "\"pid\": \"55078\"",
                    "\"schablone\": true",
                    "\"schablone\": false"),
            "UTILMD/55078.yaml: pid: in pruefidentifikatoren.yaml mit schablone: false"),
        fall(
            "Schablone fehlt",
            kopie -> kopie.loesche(PID),
            "UTILMD/55078.yaml fehlt, laut pruefidentifikatoren.yaml mit Schablone"),
        fall(
            "unbekanntes Prädikat",
            kopie ->
                kopie.ersetzeErstes(
                    "UTILMD/bedingungen.yaml",
                    "praedikat: {vorhanden: {segment: \"STS+7++ZG9/ZH1/ZH2\"",
                    "praedikat: {gibts: {segment: \"STS+7++ZG9/ZH1/ZH2\""),
            "UTILMD/bedingungen.yaml: bedingungen.7.praedikat: unbekanntes Prädikat gibts"),
        fall(
            "Lücke in der Zeittabelle",
            kopie ->
                kopie.ersetze(
                    ZEIT,
                    "{von: \"2000-03-26T01:00:00Z\", bis: \"2000-10-29T01:00:00Z\"",
                    "{von: \"2000-03-26T01:00:00Z\", bis: \"2000-10-29T00:00:00Z\""),
            "zeittabelle.abschnitte: Zeittabelle hat eine Lücke oder Überlappung bei"
                + " 2000-10-29T01:00:00Z"),
        fall(
            "Zeittabelle ohne Wechsel",
            kopie ->
                kopie.ersetze(
                    ZEIT,
                    "bis: \"2001-03-25T01:00:00Z\", sommerzeit: false",
                    "bis: \"2001-03-25T01:00:00Z\", sommerzeit: true"),
            "zeittabelle.abschnitte: Zeittabelle wechselt bei 2000-10-29T01:00:00Z nicht die Zeit"),
        fall(
            "Zeittabelle endet vor tabelle_bis",
            kopie ->
                kopie.ersetze(
                    ZEIT,
                    "tabelle_bis: \"2033-03-27T01:00:00Z\"",
                    "tabelle_bis: \"2034-03-26T01:00:00Z\""),
            "zeittabelle.abschnitte: letzter Abschnitt endet nicht bei tabelle_bis"
                + " 2034-03-26T01:00:00Z"),
        fall(
            "Abschnitt ohne Uhrzeit",
            kopie -> kopie.ersetze(ZEIT, "{von: \"2000-03-26T01:00:00Z\"", "{von: \"2000-03-26\""),
            "zeittabelle.abschnitte[0].von: kein Zeitpunkt in UTC"),
        fall(
            "tabelle_bis ohne Uhrzeit",
            kopie ->
                kopie.ersetze(
                    ZEIT, "tabelle_bis: \"2032-10-31T01:00:00Z\"", "tabelle_bis: \"2032-10-31\""),
            "bedingungen.490.praedikat.zeitzone.tabelle_bis: kein Zeitpunkt in UTC"),
        fall(
            "Bedingungsnummer mit Buchstaben",
            kopie -> kopie.ersetzeErstes("UTILMD/bedingungen.yaml", "  \"38\":", "  \"3B\":"),
            "UTILMD/bedingungen.yaml: bedingungen.3B: Schlüssel ist keine Bedingungsnummer"),
        fall(
            "Anforderung ohne Verstoßart",
            kopie ->
                kopie.ersetzeErstes(
                    "UTILMD/bedingungen.yaml", "    verstoss: REFERENZ_INTERN\n", ""),
            "UTILMD/bedingungen.yaml: bedingungen.41: Anforderung ohne verstoss"),
        fall(
            "gemeinsame Bedingung mit anderer Wirkung",
            kopie ->
                kopie.ersetzeErstes(
                    "UTILMD/bedingungen.yaml",
                    "  \"38\":",
                    "  \"490\":\n"
                        + "    art: voraussetzung\n"
                        + "    wirkung: hinweis\n"
                        + "    pruefbarkeit: ja\n"
                        + "    q: \"1:1\"\n"
                        + "    beschreibung: \"anders\"\n"
                        + "  \"38\":"),
            "widerspricht der gemeinsamen Fassung"),
        fall(
            "unbekannte Verstoßart im ERC",
            kopie ->
                kopie.ersetzeErstes(
                    "fehler/aperak.yaml", "\"art\": \"PFLICHT_FEHLT\"", "\"art\": \"PFLICHT\""),
            "fehler/aperak.yaml: verstoesse[0].art: unbekannte Verstoßart PFLICHT"),
        fall(
            "Verstoßart ohne ERC",
            kopie ->
                kopie.ersetzeErstes(
                    "fehler/aperak.yaml",
                    "\"art\": \"ZEITINTERVALL_NEGATIV\"",
                    "\"art\": \"FORMAT\""),
            "fehler/aperak.yaml: kein ERC für ZEITINTERVALL_NEGATIV"),
        fall(
            "Kennung fehlt, Dateien liegen vor",
            kopie ->
                kopie.ersetze(
                    "formatversion.yaml", "\"unh\":\n  \"UTILMD\":", "\"unh\":\n  \"UTILMX\":"),
            "unh.UTILMD fehlt"),
        fall(
            "Schablone mit unbekannter PID",
            kopie -> kopie.ersetze(PID, "pid: 55078", "pid: 55999"),
            "UTILMD/55078.yaml: pid: fehlt in pruefidentifikatoren.yaml"),
        fall(
            "Schablone unter falschem Dateinamen",
            kopie -> kopie.ersetze(PID, "pid: 55078", "pid: 55080"),
            "UTILMD/55078.yaml: pid: passt nicht zum Dateinamen"),
        fall(
            "Beginn der Gültigkeit kein Datum",
            kopie ->
                kopie.ersetze(
                    "formatversion.yaml",
                    "\"gueltig_ab\": \"2026-10-01\"",
                    "\"gueltig_ab\": \"01.10.2026\""),
            "formatversion.yaml: gueltig_ab: kein Datum JJJJ-MM-TT"),
        fall(
            "CONTRL-Code fehlt in der Codeliste der Ebene",
            kopie ->
                kopie.ersetze(
                    "fehler/contrl.yaml",
                    "\"UCS\": [13, 15, 16, 22, 35, 36]",
                    "\"UCS\": [13, 15, 16, 22, 36]"),
            "fehler/contrl.yaml: erlaubte_codes.UCS: Code 35 für NACHRICHT_ZU_GROSS fehlt"),
        fall(
            "CONTRL-Befund auf unbekannter Ebene",
            kopie ->
                kopie.ersetzeErstes(
                    "fehler/contrl.yaml", "\"ebene\": \"UCI\"", "\"ebene\": \"UCX\""),
            "fehler/contrl.yaml: befunde[0].ebene: unbekannte Ebene UCX"),
        fall(
            "Schablone nutzt einen EBD ohne Antwortcodes",
            kopie -> kopie.ersetze("gemeinsam/ebd-antwortcodes.yaml", "\"E_0624\":", "\"E_0699\":"),
            "gemeinsam/ebd-antwortcodes.yaml: ebd: E_0624 fehlt"),
        fall(
            "Zeitintervall mit falscher Verstoßart",
            kopie ->
                kopie.ersetze(INTERVALLE, "verstoss: ZEITINTERVALL_NEGATIV", "verstoss: FORMAT"),
            "gemeinsam/zeitintervalle.yaml: fehler.verstoss: erwartet ZEITINTERVALL_NEGATIV"),
        fall(
            "Zeitintervall in fremder Gruppe",
            kopie ->
                kopie.ersetze(
                    INTERVALLE, "{art: diese, sg: \"SG10\"}", "{art: diese, sg: \"SG9\"}"),
            "gemeinsam/zeitintervalle.yaml: paare[2].bereich: Bereich passt nicht zur Gruppe des"
                + " Beginns"),
        fall(
            "Zeitreihe mit falscher Verstoßart",
            kopie ->
                kopie.ersetze(ZEITREIHEN, "verstoss: ZEITREIHE_UNVOLLSTAENDIG", "verstoss: FORMAT"),
            "gemeinsam/zeitreihen.yaml: fehler.verstoss: erwartet ZEITREIHE_UNVOLLSTAENDIG"),
        fall(
            "Zeitreihe mit unbekannter Regel",
            kopie -> kopie.ersetze(ZEITREIHEN, "im_zeitraum]", "im_takt]"),
            "gemeinsam/zeitreihen.yaml: pruefungen[0].regeln[3]: unbekannte Regel im_takt"),
        fall(
            "Zeitreihe mit Raster ohne ISO-Dauer",
            kopie -> kopie.ersetze(ZEITREIHEN, "raster: \"PT15M\"", "raster: \"15 min\""),
            "gemeinsam/zeitreihen.yaml: pruefungen[0].raster: keine ISO-Dauer"),
        fall(
            "Zeitreihe je Gruppe ohne Gruppenname",
            kopie -> kopie.ersetze(ZEITREIHEN, "je: \"SG9\"", "je: \"LIN\""),
            "gemeinsam/zeitreihen.yaml: pruefungen[0].werte.je: keine Segmentgruppe"),
        fall(
            "Zeitreihe mit Werten ohne Segmentgruppe",
            kopie -> kopie.ersetze(ZEITREIHEN, "beginn: \"SG10/DTM+163\"", "beginn: \"DTM+163\""),
            "gemeinsam/zeitreihen.yaml: pruefungen[0]: Zeitraum und Werte brauchen eine"
                + " Segmentgruppe"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("kaputteRegeln")
  void kaputteRegelnBrechenMitDateiUndPfadAb(
      String fall, UnaryOperator<Regelkopie> aenderung, String meldung) {
    var kopie = aenderung.apply(Regelkopie.von(wurzel, "2026-10-01"));

    assertThatThrownBy(kopie::lade).isInstanceOf(Regelfehler.class).hasMessageContaining(meldung);
  }

  @Test
  void unveraenderteKopieLaedt() {
    var regelwerk = Regelkopie.von(wurzel, "2026-10-01").lade();

    assertThat(regelwerk.versionen()).singleElement();
  }

  @Test
  void zeitreihenGeltenNurFuerDieMscons() {
    var version = Regelkopie.von(wurzel, "2026-10-01").lade().versionen().getFirst();

    assertThat(version.regeln("UTILMD").orElseThrow().zeitreihen()).isEmpty();
    assertThat(version.regeln("MSCONS").orElseThrow().zeitreihen())
        .singleElement()
        .satisfies(zeitreihe -> {
          assertThat(zeitreihe.pids())
              .containsExactlyInAnyOrder(
                  new Pruefidentifikator(13018), new Pruefidentifikator(13025));
          assertThat(zeitreihe.raster()).isEqualTo(Duration.ofMinutes(15));
          assertThat(zeitreihe.je()).isEqualTo("SG9");
          assertThat(zeitreihe.regeln()).containsExactly(Zeitreihenregel.Regel.values());
        });
  }

  @Test
  @Tag("last")
  void dateiMitGenauZweiMebibyteWirdAngenommen() {
    var inhalt = "a: \"" + "x".repeat(2 * 1024 * 1024 - 6) + "\"\n";
    var kopie = Regelkopie.von(wurzel, "2026-10-01").schreibe("UTILMD/gross.yaml", inhalt);

    assertThat(inhalt.length()).isEqualTo(2 * 1024 * 1024);
    assertThat(kopie.lade().versionen()).singleElement();
  }

  @Test
  void zweiVersionenAmSelbenTagWerdenAbgelehnt() {
    var erste = Regelkopie.von(wurzel, "2026-10-01");
    Regelkopie.von(wurzel, "2026-10-01-kopie");

    assertThatThrownBy(erste::lade)
        .isInstanceOf(Regelfehler.class)
        .hasMessageContaining("Zwei Formatversionen gelten ab 2026-10-01");
  }

  @Test
  void ohneFormatversionGibtEsKeinRegelwerk() {
    assertThatThrownBy(() -> Regelkopie.lade(List.of(wurzel.toUri().toString())))
        .isInstanceOf(Regelfehler.class)
        .hasMessageStartingWith("Keine Formatversion unter");
  }

  private static Arguments fall(String name, UnaryOperator<Regelkopie> aenderung, String meldung) {
    return Arguments.of(name, aenderung, meldung);
  }
}
