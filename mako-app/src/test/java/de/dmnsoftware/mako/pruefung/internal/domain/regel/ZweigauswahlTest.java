package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.a;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.b;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.FALSCH;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.UNBEKANNT;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.WAHR;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class ZweigauswahlTest {

  private final Normalform zweiZweige =
      new Normalform(
          Verknuepfung.GENAU_EINER,
          List.of(new Zweig(b(1), List.of(a(901))), new Zweig(b(2), List.of(a(902), a(903)))));

  @Test
  void keinWaechterWahrDannGreiftDieZeileNicht() {
    assertThat(waehle(Map.of(1, FALSCH, 2, FALSCH), Map.of()))
        .isEqualTo(new Zweigwahl.GreiftNicht());
  }

  @Test
  void einWaechterWahrUndErfuellt() {
    assertThat(waehle(Map.of(1, FALSCH, 2, WAHR), Map.of(902, WAHR, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Erfuellt(zweiZweige.zweige().get(1)));
  }

  @Test
  void einWaechterWahrUndVerletztMeldetDieErsteVerletzteAnforderung() {
    assertThat(waehle(Map.of(1, FALSCH, 2, WAHR), Map.of(902, WAHR, 903, FALSCH)))
        .isEqualTo(new Zweigwahl.Verletzt(zweiZweige.zweige().get(1), a(903)));
  }

  @Test
  void mehrereWahrDannZaehltDerErsteErfuellte() {
    assertThat(waehle(Map.of(1, WAHR, 2, WAHR), Map.of(901, FALSCH, 902, WAHR, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Erfuellt(zweiZweige.zweige().get(1)));
  }

  @Test
  void mehrereWahrUndKeinerErfuelltMeldetDenErstenZweig() {
    assertThat(waehle(Map.of(1, WAHR, 2, WAHR), Map.of(901, FALSCH, 902, FALSCH, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Verletzt(zweiZweige.zweige().getFirst(), a(901)));
  }

  @Test
  void unbekannterWaechterGibtNieEinenFehler() {
    assertThat(waehle(Map.of(1, UNBEKANNT, 2, FALSCH), Map.of())).isEqualTo(new Zweigwahl.Offen());
    assertThat(waehle(Map.of(1, UNBEKANNT, 2, WAHR), Map.of(902, FALSCH, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Offen());
  }

  @Test
  void unbekannterWaechterHindertKeinenErfuelltenZweig() {
    assertThat(waehle(Map.of(1, UNBEKANNT, 2, WAHR), Map.of(902, WAHR, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Erfuellt(zweiZweige.zweige().get(1)));
  }

  @Test
  void unbekannteAnforderungGibtKeinenFehler() {
    assertThat(waehle(Map.of(1, FALSCH, 2, WAHR), Map.of(902, UNBEKANNT, 903, WAHR)))
        .isEqualTo(new Zweigwahl.Offen());
    assertThat(waehle(Map.of(1, FALSCH, 2, WAHR), Map.of(902, UNBEKANNT, 903, FALSCH)))
        .isEqualTo(new Zweigwahl.Verletzt(zweiZweige.zweige().get(1), a(903)));
  }

  @Test
  void zeileOhneBedingungIstImmerErfuellt() {
    assertThat(Auswerter.waehle(Normalform.IMMER, id -> FALSCH, anforderung -> FALSCH))
        .isEqualTo(new Zweigwahl.Erfuellt(Normalform.IMMER.einziger()));
  }

  private Zweigwahl waehle(Map<Integer, Wahrheit> waechter, Map<Integer, Wahrheit> anforderungen) {
    return Auswerter.waehle(
        zweiZweige,
        id -> waechter.get(id.nummer()),
        anforderung -> anforderungen.get(((Anforderung.Bedingung) anforderung).id().nummer()));
  }

  @Test
  void gemeinsameAnforderungZaehltAuchWennKeinWaechterDesOderGreift() {
    var form =
        new Normalisierer(Ausdruecke.katalog())
            .normalisiere(AusdruckParser.lies(Ausdruecke.ZEITPUNKT_MSCONS));
    var sommer = Map.of(490, WAHR, 491, FALSCH, 130, FALSCH, 133, FALSCH);

    assertThat(Auswerter.waehle(form, id -> sommer.get(id.nummer()), alleWahrAusser(495)))
        .isEqualTo(new Zweigwahl.Verletzt(form.zweige().getFirst(), a(495)));
    assertThat(Auswerter.waehle(form, id -> sommer.get(id.nummer()), alleWahrAusser()))
        .isEqualTo(new Zweigwahl.Erfuellt(form.zweige().getFirst()));
  }

  @Test
  void bedingteAnforderungGreiftNurMitIhremWaechter() {
    var form =
        new Normalisierer(Ausdruecke.katalog())
            .normalisiere(AusdruckParser.lies(Ausdruecke.ZEITPUNKT_MSCONS));
    var mitAenderung = Map.of(490, WAHR, 491, FALSCH, 130, WAHR, 133, FALSCH);
    var unklar = Map.of(490, WAHR, 491, FALSCH, 130, UNBEKANNT, 133, FALSCH);

    assertThat(Auswerter.waehle(form, id -> mitAenderung.get(id.nummer()), alleWahrAusser(130)))
        .isEqualTo(new Zweigwahl.Verletzt(form.zweige().getFirst(), a(130)));
    assertThat(Auswerter.waehle(form, id -> mitAenderung.get(id.nummer()), alleWahrAusser(133)))
        .isEqualTo(new Zweigwahl.Erfuellt(form.zweige().getFirst()));
    assertThat(Auswerter.waehle(form, id -> unklar.get(id.nummer()), alleWahrAusser(130)))
        .isEqualTo(new Zweigwahl.Offen());
  }

  @Test
  void genauEinFormatPrueftDerAuswerterSelbst() {
    var form =
        new Normalisierer(Ausdruecke.katalog())
            .normalisiere(AusdruckParser.lies("[131] ∧ ([951] ⊻ [950])"));
    var anforderung = form.einziger().anforderungen().getFirst();

    assertThat(Auswerter.waehle(form, id -> WAHR, alleWahrAusser(950)))
        .isEqualTo(new Zweigwahl.Erfuellt(form.einziger()));
    assertThat(Auswerter.waehle(form, id -> WAHR, alleWahrAusser()))
        .isEqualTo(new Zweigwahl.Verletzt(form.einziger(), anforderung));
    assertThat(Auswerter.waehle(form, id -> WAHR, alleWahrAusser(950, 951)))
        .isEqualTo(new Zweigwahl.Verletzt(form.einziger(), anforderung));
  }

  private static Function<Anforderung, Wahrheit> alleWahrAusser(int... verletzt) {
    var nummern = Arrays.stream(verletzt).boxed().toList();
    return anforderung ->
        Wahrheit.von(!nummern.contains(((Anforderung.Bedingung) anforderung).id().nummer()));
  }
}
