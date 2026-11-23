package de.dmnsoftware.simulator.postfach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DateisystemPostfachTest {

  @TempDir Path kanal;

  private DateisystemPostfach postfach;
  private Path ausgang;

  @BeforeEach
  void anlegen() throws IOException {
    postfach = new DateisystemPostfach(kanal, 100);
    ausgang = Files.createDirectories(kanal.resolve("ausgang"));
  }

  @Test
  void holtDieDateienDerAppAusIhremAusgangUndRaeumtSieWeg() throws IOException {
    Files.writeString(ausgang.resolve("b.txt"), "B");
    Files.writeString(ausgang.resolve("a.txt"), "A");

    var dateien = postfach.abholen(10);

    assertThat(dateien).extracting(Postfach.Datei::name).containsExactly("a.txt", "b.txt");
    assertThat(ausgang).isEmptyDirectory();
    assertThat(namen("abgeholt")).containsExactly("a.txt", "b.txt");
  }

  @Test
  void uebergehtEntwuerfeVersteckteDateienUndSymlinks() throws IOException {
    Files.writeString(ausgang.resolve("halb.txt.tmp"), "x");
    Files.writeString(ausgang.resolve(".versteckt"), "x");
    Files.createSymbolicLink(
        ausgang.resolve("link.txt"), Files.writeString(kanal.resolve("geheim.txt"), "x"));

    assertThat(postfach.abholen(10)).isEmpty();
  }

  @Test
  void zuGrosseDateiWirdWeggeraeumtAberNichtGelesen() throws IOException {
    Files.write(ausgang.resolve("gross.txt"), new byte[101]);

    assertThat(postfach.abholen(10)).isEmpty();
    assertThat(namen("abgeholt")).containsExactly("gross.txt");
  }

  @Test
  void hoechstensSovieleWieVerlangt() throws IOException {
    for (int i = 0; i < 4; i++) {
      Files.writeString(ausgang.resolve("d" + i + ".txt"), "x");
    }

    assertThat(postfach.abholen(2)).hasSize(2);
  }

  @Test
  void legtAntwortenOhneEntwurfInDenEingangDerApp() throws IOException {
    postfach.ablegen("UTILMD__a_b_20261123_1.txt", "UNB+'".getBytes());

    assertThat(namen("eingang")).containsExactly("UTILMD__a_b_20261123_1.txt");
  }

  @ParameterizedTest
  @ValueSource(strings = {"../raus.txt", "a/b.txt", ".versteckt", "x.tmp"})
  void unzulaessigerNameWirdNichtAbgelegt(String name) {
    assertThatIllegalArgumentException().isThrownBy(() -> postfach.ablegen(name, new byte[1]));
  }

  private List<String> namen(String ordner) throws IOException {
    try (var liste = Files.list(kanal.resolve(ordner))) {
      return liste.map(datei -> datei.getFileName().toString()).sorted().toList();
    }
  }
}
