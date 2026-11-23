package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class RegelwerkLadenTest {

  private static final Formatversion VERSION =
      new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
          .lade(List.of("classpath*:regeln/"))
          .versionen()
          .getFirst();

  @Test
  void regelnLadenMitStandUndKennungen() {
    assertThat(VERSION.gueltigAb()).isEqualTo(LocalDate.of(2026, 10, 1));
    assertThat(VERSION.regelstand().verzeichnis()).isEqualTo("2026-10-01");
    assertThat(VERSION.regelstand().sha256()).matches("[0-9a-f]{64}");
    assertThat(VERSION.kennungen())
        .containsEntry("UTILMD", Nachrichtenkennung.UTILMD)
        .containsEntry("MSCONS", Nachrichtenkennung.MSCONS)
        .containsEntry("APERAK", Nachrichtenkennung.APERAK)
        .containsEntry("CONTRL", Nachrichtenkennung.CONTRL);
  }

  @Test
  void alleFuenfundzwanzigSchablonen() {
    assertThat(VERSION.regeln("UTILMD").orElseThrow().schablonen()).hasSize(21);
    assertThat(VERSION.regeln("MSCONS").orElseThrow().schablonen()).hasSize(5);
    assertThat(VERSION.regeln("APERAK").orElseThrow().schablonen()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "UTILMD, 55077, 100", "UTILMD, 55078, 161", "UTILMD, 55080, 86", "UTILMD, 55001, 142",
    "UTILMD, 55002, 154", "UTILMD, 55003, 80", "MSCONS, 13017, 158", "MSCONS, 13025, 153",
    "MSCONS, 13018, 153", "MSCONS, 13019, 154", "UTILMD, 55004, 72", "UTILMD, 55005, 64",
    "UTILMD, 55006, 59", "UTILMD, 55007, 71", "UTILMD, 55008, 58", "UTILMD, 55009, 53",
    "UTILMD, 55010, 77", "UTILMD, 55011, 53", "UTILMD, 55012, 49", "UTILMD, 55037, 56",
    "UTILMD, 55036, 58", "UTILMD, 55038, 63", "UTILMD, 55016, 62", "UTILMD, 55017, 67",
    "UTILMD, 55018, 69", "MSCONS, 13006, 74",
  })
  void zeilenzahlJePidWieImAuszug(String typ, int pid, int zeilen) {
    var schablone =
        VERSION.regeln(typ).orElseThrow().schablone(new Pruefidentifikator(pid)).orElseThrow();

    assertThat(schablone.zeilen()).isEqualTo(zeilen);
  }
}
