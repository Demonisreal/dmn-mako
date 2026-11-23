package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class YamlRegelwerkLaderTest {

  private static final String PID = "UTILMD/55078.yaml";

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
            "UTILMD/bedingungen.yaml: bedingungen.7.praedikat: unbekanntes Prädikat gibts"));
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
