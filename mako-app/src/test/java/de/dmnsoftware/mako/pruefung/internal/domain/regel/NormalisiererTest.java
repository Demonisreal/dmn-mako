package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.a;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.b;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.genauEines;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.oder;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.und;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NormalisiererTest {

  private final Normalisierer normalisierer = new Normalisierer(Ausdruecke.katalog());

  @Test
  void paketeImMsconsWaehlenUeberIhreVoraussetzung() {
    assertThat(form("[4P0..1] ⊻ [5P0..1]"))
        .isEqualTo(
            new Normalform(
                Verknuepfung.GENAU_EINER,
                List.of(
                    new Zweig(b(92), List.of(paket(4, 0, 1))),
                    new Zweig(b(93), List.of(paket(5, 0, 1))))));
  }

  @Test
  void zeitbausteinInnerhalbEinerAuswahlMitGemeinsamerAnforderung() {
    assertThat(form("((([UB1] ∧ [119]) ⊻ ([931] [38]) ⊻ ([931] [144])) ∧ [495])"))
        .isEqualTo(
            new Normalform(
                Verknuepfung.GENAU_EINER,
                List.of(
                    new Zweig(und(b(490), b(119)), List.of(a(931), a(932), a(495))),
                    new Zweig(und(b(491), b(119)), List.of(a(931), a(933), a(495))),
                    new Zweig(b(38), List.of(a(931), a(495))),
                    new Zweig(b(144), List.of(a(931), a(495))))));
  }

  @Test
  void idArtImMsconsZeile9244() {
    var text =
        "([951] (([510] ∧ [35]) ∨ ([535] ∧ ([32] ∧ ([36] ∨ [80]))))) ⊻ ([960] [575] ∧ [35] ∧"
            + " ([36] ∨ [33]))";

    assertThat(form(text))
        .isEqualTo(
            new Normalform(
                Verknuepfung.GENAU_EINER,
                List.of(
                    new Zweig(oder(b(35), und(b(32), oder(b(36), b(80)))), List.of(a(951))),
                    new Zweig(und(b(35), oder(b(36), b(33))), List.of(a(960))))));
  }

  @Test
  void formateOhneVoraussetzungSchliessenSichAus() {
    assertThat(form("[131] ∧ (([951] ∧ [510] ∧ [522]) ⊻ ([950] ∧ [514] ∧ ([523] ∨ [525])))"))
        .isEqualTo(
            einzig(b(131), new Anforderung.GenauEine(List.of(List.of(a(951)), List.of(a(950))))));
  }

  @Test
  void zeitbausteinNachAllgemeinenFestlegungen() {
    assertThat(form("[UB1]"))
        .isEqualTo(
            new Normalform(
                Verknuepfung.GENAU_EINER,
                List.of(
                    new Zweig(b(490), List.of(a(931), a(932))),
                    new Zweig(b(491), List.of(a(931), a(933))))));
  }

  @Test
  void wiederholbarkeitUnterBooleschemWaechter() {
    assertThat(form("[2061] ∧ ([476] ⊻ [478])"))
        .isEqualTo(einzig(genauEines(b(476), b(478)), a(2061)));
  }

  @Test
  void referenzMitWirkungAnforderungGiltOhneWaechter() {
    assertThat(form("[914] ∧ [937] [41]"))
        .isEqualTo(einzig(Bedingungsausdruck.IMMER, a(914), a(937), a(41)));
  }

  @Test
  void bedingteAnforderungenUnterOderLassenDieGemeinsamenStehen() {
    var abstand =
        new Anforderung.Auswahl(
            Verknuepfung.MINDESTENS_EINER,
            List.of(new Zweig(b(130), List.of(a(130))), new Zweig(b(133), List.of(a(133)))));

    assertThat(form(Ausdruecke.ZEITPUNKT_MSCONS))
        .isEqualTo(
            new Normalform(
                Verknuepfung.GENAU_EINER,
                List.of(
                    new Zweig(b(490), List.of(a(931), a(932), a(495), abstand)),
                    new Zweig(b(491), List.of(a(931), a(933), a(495), abstand)))));
  }

  @Test
  void bedingteAnforderungAlleinIstKeinWaechterDerZeile() {
    assertThat(form("[130]"))
        .isEqualTo(
            einzig(
                Bedingungsausdruck.IMMER,
                new Anforderung.Auswahl(
                    Verknuepfung.EINZIG, List.of(new Zweig(b(130), List.of(a(130)))))));
  }

  @Test
  void formatVorVoraussetzungIstImplikation() {
    assertThat(form("[931] [490]")).isEqualTo(einzig(b(490), a(931)));
  }

  @Test
  void nurHinweiseErgebenKeineBedingung() {
    assertThat(form("[553]")).isEqualTo(Normalform.IMMER);
    assertThat(form("[510] ∨ [553]")).isEqualTo(Normalform.IMMER);
  }

  @Test
  void operandAusHinweisenWirdGestrichen() {
    assertThat(form("[553] ⊻ [476]")).isEqualTo(einzig(b(476)));
    assertThat(normalisierer.ohneHinweise(AusdruckParser.lies("[553] ⊻ ([476] ∧ [510])")))
        .contains(b(476));
  }

  @Test
  void paketOhneVoraussetzungHatKeinenWaechter() {
    assertThat(form("[1P0..5]")).isEqualTo(einzig(Bedingungsausdruck.IMMER, paket(1, 0, 5)));
  }

  @Test
  void reineVoraussetzungenBleibenBoolesch() {
    assertThat(form("[476] ∨ [478]")).isEqualTo(einzig(oder(b(476), b(478))));
    assertThat(form("[32] [36]")).isEqualTo(einzig(und(b(32), b(36))));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "[931] ∨ [932]                    | ∨ zwischen Formatbedingungen ohne Voraussetzung",
        "[931] ⊻ ([932] [490])            | Operand mit Anforderungen, aber ohne Voraussetzung,"
            + " neben einem Operanden mit Voraussetzung",
        "([931] [553]) ⊻ ([932] [490])    | Operand mit Anforderungen, aber ohne Voraussetzung,"
            + " neben einem Operanden mit Voraussetzung",
        "[UB1] ∧ [4P0..1] ⊻ [5P0..1]      | Verschiedene Operatoren ohne Klammern an Stelle 18",
        "[UB1] ∧ ([4P0..1] ⊻ [5P0..1])    | Zwei Auswahlen mit Anforderungen in einer"
            + " Und-Verknüpfung lassen sich nicht normalisieren",
        "[9999]                           | Bedingung [9999] unbekannt",
        "[UB3]                            | Zeitbaustein [UB3] unbekannt",
        "[7P0..1]                         | Paket [7P] unbekannt",
      })
  void nichtEindeutigeAusdrueckeWerdenAbgelehnt(String text, String meldung) {
    assertThatThrownBy(() -> form(text)).isInstanceOf(Ausdrucksfehler.class).hasMessage(meldung);
  }

  @Test
  void paketvoraussetzungDarfNichtsVerlangen() {
    var katalog = Ausdruecke.katalog();
    var mitFormat =
        new Bedingungskatalog(katalog.wirkungen(), katalog.zeitbausteine(), Map.of(2, b(931)));

    assertThatThrownBy(() -> new Normalisierer(mitFormat).normalisiere(new Paketmerkmal(2, 0, 1)))
        .isInstanceOf(Ausdrucksfehler.class)
        .hasMessage("Paketvoraussetzung von [2P] enthält Anforderungen");
  }

  private Normalform form(String text) {
    return normalisierer.normalisiere(AusdruckParser.lies(text));
  }

  private static Anforderung.Paketzaehlung paket(int paket, int mindestens, int hoechstens) {
    return new Anforderung.Paketzaehlung(new Paketmerkmal(paket, mindestens, hoechstens));
  }

  private static Normalform einzig(Bedingungsausdruck waechter, Anforderung... anforderungen) {
    return new Normalform(
        Verknuepfung.EINZIG, List.of(new Zweig(waechter, List.of(anforderungen))));
  }
}
