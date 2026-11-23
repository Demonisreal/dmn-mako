package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.a;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdruecke.b;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.FALSCH;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.UNBEKANNT;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.WAHR;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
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
}
