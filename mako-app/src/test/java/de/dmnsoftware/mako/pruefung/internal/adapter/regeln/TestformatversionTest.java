package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Status;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestformatversionTest {

  static final Nachrichtenkennung TESTKENNUNG =
      new Nachrichtenkennung("UTILMD", "D", "11A", "UN", "S9.9");

  private static final List<Integer> UTILMD_PIDS =
      List.of(
          55001, 55002, 55003, 55004, 55005, 55006, 55007, 55008, 55009, 55010, 55011, 55012, 55016,
          55017, 55018, 55036, 55037, 55038, 55077, 55078, 55080);

  @TempDir static Path wurzel;

  private static Formatversionswahl wahl;

  @BeforeAll
  static void beideStaendeLaden() {
    var kopie =
        Regelkopie.von(wurzel, "2099-04-01")
            .ersetze(
                "formatversion.yaml",
                "\"gueltig_ab\": \"2026-10-01\"",
                "\"gueltig_ab\": \"2099-04-01\"")
            .ersetzeErstes(
                "formatversion.yaml",
                "\"bezeichnung\": \"",
                "\"bezeichnung\": \"TESTFORMATVERSION, keine BDEW-Version. ")
            .ersetze("formatversion.yaml", "\"0057\": \"S2.2\"", "\"0057\": \"S9.9\"")
            .ersetze("formatversion.yaml", "UTILMD:D:11A:UN:S2.2", "UTILMD:D:11A:UN:S9.9")
            .ersetze("UTILMD/struktur.yaml", "    - \"S2.2\"", "    - \"S9.9\"")
            .ersetze(
                "UTILMD/55078.yaml",
                "kennung: \"DTM+92\", name: \"Beginn zum\", status: [{s: \"muss\"}]",
                "kennung: \"DTM+92\", name: \"Beginn zum\", status: [{s: \"kann\"}]");
    for (var pid : UTILMD_PIDS) {
      kopie.ersetze("UTILMD/" + pid + ".yaml", "{c: \"S2.2\", op: X}", "{c: \"S9.9\", op: X}");
    }
    wahl =
        new Formatversionswahl(
            Regelkopie.lade(List.of("classpath*:regeln/", kopie.wurzelmuster())));
  }

  @Test
  void kennungUndStichtagWaehlenDenStand() {
    var echt =
        wahl.waehle(Nachrichtenkennung.UTILMD, Instant.parse("2026-10-05T09:15:00Z")).orElseThrow();
    var test = wahl.waehle(TESTKENNUNG, Instant.parse("2099-04-01T08:00:00Z")).orElseThrow();

    assertThat(echt.regelstand().verzeichnis()).isEqualTo("2026-10-01");
    assertThat(test.regelstand().verzeichnis()).isEqualTo("2099-04-01");
    assertThat(test.regelstand().sha256()).isNotEqualTo(echt.regelstand().sha256());
    assertThat(wahl.waehle(TESTKENNUNG, Instant.parse("2026-10-05T09:15:00Z"))).isEmpty();
    assertThat(wahl.waehle(Nachrichtenkennung.UTILMD, Instant.parse("2099-04-01T08:00:00Z")))
        .isEmpty();
    assertThat(wahl.waehle(Nachrichtenkennung.MSCONS, Instant.parse("2099-04-01T08:00:00Z")))
        .map(Formatversion::gueltigAb)
        .hasValueSatisfying(datum -> assertThat(datum).hasYear(2099));
  }

  @Test
  void geaenderteRegelGiltNurImTeststand() {
    var echt =
        wahl.waehle(Nachrichtenkennung.UTILMD, Instant.parse("2026-10-05T09:15:00Z")).orElseThrow();
    var test = wahl.waehle(TESTKENNUNG, Instant.parse("2099-04-01T08:00:00Z")).orElseThrow();

    assertThat(beginnZum(echt)).isEqualTo(Status.MUSS);
    assertThat(beginnZum(test)).isEqualTo(Status.KANN);
  }

  private static Status beginnZum(Formatversion version) {
    return version
        .regeln("UTILMD")
        .orElseThrow()
        .schablone(new Pruefidentifikator(55078))
        .orElseThrow()
        .segment("00020")
        .orElseThrow()
        .status()
        .getFirst()
        .status();
  }
}
