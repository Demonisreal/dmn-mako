package de.dmnsoftware.kalender;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WerktagsdateienTest {

  private static final Year JAHR = Year.of(2026);

  private static final String PFLICHTTAGE =
      """
      2026-01-01;Neujahr
      2026-12-24;Heiligabend
      2026-12-25;1. Weihnachtstag
      2026-12-26;2. Weihnachtstag
      2026-12-31;Silvester
      """;

  @TempDir Path klassenpfad;

  @Test
  void jedeZeileWirdEinFeiertag() {
    var jahr = Werktagsdateien.lesen(JAHR, "2026-01-06;Heilige Drei Könige\n" + PFLICHTTAGE);

    assertThat(jahr.jahr()).isEqualTo(JAHR);
    assertThat(jahr.feiertage())
        .hasSize(6)
        .first()
        .isEqualTo(new Feiertag(LocalDate.of(2026, 1, 6), "Heilige Drei Könige"));
  }

  @Test
  void leerzeichenUmDieBezeichnungFallenWeg() {
    var jahr = Werktagsdateien.lesen(JAHR, "2026-01-06; Heilige Drei Könige \n" + PFLICHTTAGE);

    assertThat(jahr.feiertage().getFirst().bezeichnung()).isEqualTo("Heilige Drei Könige");
  }

  @Test
  void zeilenendenAusWindowsStoerenNicht() {
    var jahr = Werktagsdateien.lesen(JAHR, PFLICHTTAGE.replace("\n", "\r\n"));

    assertThat(jahr.feiertage())
        .last()
        .isEqualTo(new Feiertag(LocalDate.of(2026, 12, 31), "Silvester"));
  }

  @Test
  void datumAusEinemAnderenJahrWirdAbgelehnt() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Werktagsdateien.lesen(JAHR, PFLICHTTAGE + "2027-01-01;Neujahr\n"))
        .withMessage("2027-01-01 gehört nicht ins Jahr 2026");
  }

  @Test
  void dubletteWirdAbgelehnt() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Werktagsdateien.lesen(JAHR, PFLICHTTAGE + "2026-12-24;Heiligabend\n"))
        .withMessage("2026-12-24 steht doppelt im Jahr 2026");
  }

  @Test
  void fehlenderPflichttagWirdAbgelehnt() {
    var ohneZweitenFeiertag = PFLICHTTAGE.replace("2026-12-26;2. Weihnachtstag\n", "");

    assertThatIllegalArgumentException()
        .isThrownBy(() -> Werktagsdateien.lesen(JAHR, ohneZweitenFeiertag))
        .withMessage("2026-12-26 fehlt im Jahr 2026");
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-02-30", "31.12.2026", "2026-1-6", "2026-13-01"})
  void unlesbaresDatumWirdMitZeileGemeldet(String datum) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Werktagsdateien.lesen(JAHR, PFLICHTTAGE + datum + ";Feiertag\n"))
        .withMessage("werktage/2026.txt Zeile 6: '" + datum + "' ist kein Datum JJJJ-MM-TT");
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-01-06", "2026-01-06;", "2026-01-06; ", ""})
  void zeileOhneBezeichnungWirdMitZeileGemeldet(String zeile) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Werktagsdateien.lesen(JAHR, zeile + "\n" + PFLICHTTAGE))
        .withMessage("werktage/2026.txt Zeile 1: '" + zeile + "' ist nicht JJJJ-MM-TT;Bezeichnung");
  }

  @Test
  void indexNenntGenauDieDateienImModul() throws IOException {
    var ordner = Path.of("src/main/resources/werktage");
    var index = Files.readAllLines(ordner.resolve("jahre.txt"));

    try (var dateien = Files.list(ordner)) {
      assertThat(dateien.map(datei -> datei.getFileName().toString()))
          .filteredOn(name -> !name.equals("jahre.txt"))
          .containsExactlyInAnyOrderElementsOf(index.stream().map(jahr -> jahr + ".txt").toList());
    }
  }

  @Test
  void jahreKommenAusDemIndex() throws IOException {
    var kalender =
        laden(Map.of("jahre.txt", "2026\n", "2026.txt", PFLICHTTAGE, "2027.txt", "kaputt"));

    assertThat(kalender.istWerktag(LocalDate.of(2026, 12, 23))).isTrue();
  }

  @Test
  void ohneIndexGibtEsKeinenKalender() {
    assertThatIllegalStateException()
        .isThrownBy(() -> laden(Map.of("2026.txt", PFLICHTTAGE)))
        .withMessage("werktage/jahre.txt fehlt im Klassenpfad");
  }

  @Test
  void leererIndexWirdAbgelehnt() {
    assertThatIllegalStateException()
        .isThrownBy(() -> laden(Map.of("jahre.txt", "", "2026.txt", PFLICHTTAGE)))
        .withMessage("werktage/jahre.txt nennt kein Jahr");
  }

  @ParameterizedTest
  @ValueSource(strings = {"26", "2026.txt", " 2026", ""})
  void indexzeileMussEinJahrSein(String zeile) {
    assertThatIllegalStateException()
        .isThrownBy(
            () -> laden(Map.of("jahre.txt", "2026\n" + zeile + "\n", "2026.txt", PFLICHTTAGE)))
        .withMessage("werktage/jahre.txt Zeile 2: '" + zeile + "' ist kein Jahr JJJJ");
  }

  @Test
  void jahrImIndexOhneDateiWirdGemeldet() {
    assertThatIllegalStateException()
        .isThrownBy(() -> laden(Map.of("jahre.txt", "2026\n2027\n", "2026.txt", PFLICHTTAGE)))
        .withMessage("werktage/2027.txt fehlt im Klassenpfad");
  }

  @Test
  void jahrZweimalImIndexWirdAbgelehnt() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> laden(Map.of("jahre.txt", "2026\n2026\n", "2026.txt", PFLICHTTAGE)))
        .withMessage("2026 steht doppelt im Kalender");
  }

  @Test
  void kaputteDateiVerhindertDasLaden() {
    var mitDublette = PFLICHTTAGE + "2026-12-31;Silvester\n";

    assertThatIllegalArgumentException()
        .isThrownBy(() -> laden(Map.of("jahre.txt", "2026\n", "2026.txt", mitDublette)))
        .withMessage("2026-12-31 steht doppelt im Jahr 2026");
  }

  @Test
  void dateienWerdenAuchAusEinemJarGelesen() throws IOException {
    var jar = klassenpfad.resolve("kalender.jar");
    try (var aus = new JarOutputStream(Files.newOutputStream(jar))) {
      for (var datei : Map.of("jahre.txt", "2026\n", "2026.txt", PFLICHTTAGE).entrySet()) {
        aus.putNextEntry(new ZipEntry("werktage/" + datei.getKey()));
        aus.write(datei.getValue().getBytes(UTF_8));
        aus.closeEntry();
      }
    }

    try (var loader = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null)) {
      var kalender = Werktagsdateien.laden(loader);

      assertThat(kalender.istWerktag(LocalDate.of(2026, 12, 24))).isFalse();
      assertThat(kalender.istWerktag(LocalDate.of(2026, 12, 28))).isTrue();
    }
  }

  private Werktagskalender laden(Map<String, String> dateien) throws IOException {
    var ordner = Files.createDirectories(klassenpfad.resolve("werktage"));
    for (var datei : dateien.entrySet()) {
      Files.writeString(ordner.resolve(datei.getKey()), datei.getValue());
    }
    try (var loader = new URLClassLoader(new URL[] {klassenpfad.toUri().toURL()}, null)) {
      return Werktagsdateien.laden(loader);
    }
  }
}
