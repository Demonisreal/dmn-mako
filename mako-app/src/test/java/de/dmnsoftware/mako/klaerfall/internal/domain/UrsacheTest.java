package de.dmnsoftware.mako.klaerfall.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class UrsacheTest {

  @ParameterizedTest
  @EnumSource(Klaerungsgrund.class)
  void jederKlaerungsgrundDerPruefungIstEineUrsache(Klaerungsgrund grund) {
    assertThat(Arrays.stream(Ursache.values()).map(Enum::name)).contains(grund.name());
  }

  @ParameterizedTest
  @EnumSource(de.dmnsoftware.mako.prozesse.api.Klaerungsgrund.class)
  void jederKlaerungsgrundDerProzesseIstEineUrsache(
      de.dmnsoftware.mako.prozesse.api.Klaerungsgrund grund) {
    assertThat(Arrays.stream(Ursache.values()).map(Enum::name)).contains(grund.name());
  }

  @ParameterizedTest
  @EnumSource(de.dmnsoftware.mako.prozesse.api.Prioritaet.class)
  void jedePrioritaetDerProzesseGibtEsAuchHier(
      de.dmnsoftware.mako.prozesse.api.Prioritaet prioritaet) {
    assertThat(Prioritaet.valueOf(prioritaet.name())).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Z10", "Z14", "Z15", "Z16", "Z17", "Z18", "Z24", "Z25", "Z26", "Z33", "Z42", "Z43", "Z44"
      })
  void codeDerZuordnungspruefungErgibtZuordnungFehlgeschlagen(String code) {
    assertThat(Ursache.fuerFehlercodes(List.of("Z29", code)))
        .isEqualTo(Ursache.ZUORDNUNG_FEHLGESCHLAGEN);
  }

  @Test
  void sonstIstEsEinAhbFehler() {
    assertThat(Ursache.fuerFehlercodes(List.of("Z29", "Z35"))).isEqualTo(Ursache.AHB_FEHLER);
    assertThat(Ursache.fuerFehlercodes(List.of())).isEqualTo(Ursache.AHB_FEHLER);
  }

  @Test
  void fremderAbsenderUndFristenHabenHohePrioritaet() {
    assertThat(Ursache.ABSENDER_NICHT_IM_KANAL.prioritaet()).isEqualTo(Prioritaet.HOCH);
    assertThat(Ursache.FRIST_ABGELAUFEN.prioritaet()).isEqualTo(Prioritaet.HOCH);
    assertThat(Ursache.SYNTAXFEHLER.prioritaet()).isEqualTo(Prioritaet.NORMAL);
  }
}
