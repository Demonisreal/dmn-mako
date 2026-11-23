package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pidangabe;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pruefidentifikatoren;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class PruefidentifikatorListeTest {

  private static final Pruefidentifikatoren LISTE =
      new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
          .lade(List.of("classpath*:regeln/"))
          .versionen()
          .getFirst()
          .pruefidentifikatoren();

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource(
      delimiter = ';',
      value = {
        "UTILMD; 55016; LFN; LFA; true; true",
        "UTILMD; 55017; LFA; LFN; true; true",
        "UTILMD; 55018; LFA; LFN; true; true",
        "UTILMD; 55001; LFN; NB; false; false",
        "UTILMD; 55002; NB; LFN; true; false",
        "UTILMD; 55003; NB; LFN; true; false",
        "UTILMD; 55077; LFN; NB; false; false",
        "UTILMD; 55078; NB; LFN; true; false",
        "UTILMD; 55080; NB; LFN; true; false",
        "UTILMD; 55010; NB; LFA; true; false",
        "UTILMD; 55011; LFA; NB; false; false",
        "UTILMD; 55012; LFA; NB; false; false",
        "UTILMD; 55004; LF; NB; false; false",
        "UTILMD; 55005; NB; LF; true; false",
        "UTILMD; 55006; NB; LF; true; false",
        "UTILMD; 55007; NB; LF; true; false",
        "UTILMD; 55008; LF; NB; false; false",
        "UTILMD; 55009; LF; NB; false; false",
        "UTILMD; 55036; NB; LFN; true; false",
        "UTILMD; 55037; NB; LFA; true; false",
        "UTILMD; 55038; NB; LFZ; true; false",
        "MSCONS; 13017; LF|MSB|NB; LF|MSB|NB|RB HKN-R; true; false",
        "MSCONS; 13018; MSB|NB; LF|MSB|NB|ÜNB; true; false",
        "MSCONS; 13019; MSB|NB; LF|NB|RB HKN-R; true; false",
        "MSCONS; 13025; MSB|NB; LF|NB|RB HKN-R|ÜNB; true; false",
        "MSCONS; 13006; LF|MSB|NB; LF|MSB|NB|ÜNB; true; false",
      })
  void schablonenPidMitRollen(
      String typ,
      int pid,
      String absender,
      String empfaenger,
      boolean empfaengerLieferant,
      boolean lieferantZuLieferant) {
    var angabe = LISTE.angabe(typ, new Pruefidentifikator(pid)).orElseThrow();

    assertThat(angabe.schablone()).isTrue();
    assertThat(angabe.absender()).containsExactlyElementsOf(Arrays.asList(absender.split("\\|")));
    assertThat(angabe.empfaenger())
        .containsExactlyElementsOf(Arrays.asList(empfaenger.split("\\|")));
    assertThat(angabe.empfaengerLieferant()).isEqualTo(empfaengerLieferant);
    assertThat(angabe.lieferantZuLieferant()).isEqualTo(lieferantZuLieferant);
  }

  @Test
  void genauSechsundzwanzigSchablonenDavonNeunzehnAnUns() {
    var schablonen = LISTE.angaben().stream().filter(Pidangabe::schablone).toList();

    assertThat(schablonen).hasSize(26);
    assertThat(schablonen.stream().filter(Pidangabe::empfaengerLieferant)).hasSize(19);
  }

  @Test
  void listeEnthaeltAuchPidsOhneSchablone() {
    assertThat(LISTE.angaben()).hasSizeGreaterThan(200);
    assertThat(LISTE.angaben().stream().map(Pidangabe::typ).distinct())
        .containsExactlyInAnyOrder("UTILMD", "MSCONS");
  }
}
