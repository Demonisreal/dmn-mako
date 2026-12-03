package de.dmnsoftware.mako.transport.internal.adapter.dateisystem;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.mako.transport.api.Kanal;
import de.dmnsoftware.mako.transport.internal.application.Abholung;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DateisystemAustauschTest {

  private static final Kanal KANAL = new Kanal("netzbetreiber", Set.of("9900000000029"));

  @TempDir Path verzeichnis;

  private DateisystemAustausch austausch;
  private Path eingang;

  @BeforeEach
  void anlegen() throws IOException {
    austausch = new DateisystemAustausch(verzeichnis);
    eingang = Files.createDirectories(verzeichnis.resolve("netzbetreiber/eingang"));
  }

  @Test
  void holtRegulaereDateienInNamensreihenfolge() throws IOException {
    Files.writeString(eingang.resolve("b.txt"), "B");
    Files.writeString(eingang.resolve("a.txt"), "A");

    var abholungen = austausch.anstehend(KANAL, 10);

    assertThat(abholungen).extracting(Abholung::datei).containsExactly("a.txt", "b.txt");
    assertThat(abholungen.getFirst().quelle()).isEqualTo("netzbetreiber/a.txt");
    assertThat(austausch.lesen(KANAL, abholungen.getFirst(), 100))
        .hasValueSatisfying(inhalt -> assertThat(new String(inhalt, ISO_8859_1)).isEqualTo("A"));
  }

  @Test
  void hoechstensSovieleWieVerlangt() throws IOException {
    for (int i = 0; i < 5; i++) {
      Files.writeString(eingang.resolve("d" + i + ".txt"), "x");
    }

    assertThat(austausch.anstehend(KANAL, 3)).hasSize(3);
  }

  @Test
  void ausVielenEintraegenBleibenNurDieKleinstenNamenStehen() {
    var anzahl = new int[1];
    Iterable<Path> eintraege =
        () ->
            IntStream.range(0, 200_000)
                .map(i -> 199_999 - i)
                .mapToObj(i -> {
                  anzahl[0]++;
                  return Path.of("d%06d.txt".formatted(i));
                })
                .iterator();

    var kleinste = DateisystemAustausch.kleinste(eintraege, 3);

    assertThat(anzahl[0]).isEqualTo(200_000);
    assertThat(kleinste)
        .extracting(Path::toString)
        .containsExactly("d000000.txt", "d000001.txt", "d000002.txt");
  }

  @Test
  void anstehendNimmtDieKleinstenNamenAusEinemVollenEingang() throws IOException {
    for (int i = 0; i < 300; i++) {
      Files.writeString(eingang.resolve("e%03d.txt".formatted(299 - i)), "x");
    }
    Files.createDirectory(eingang.resolve("a-ordner"));

    assertThat(austausch.anstehend(KANAL, 2))
        .extracting(Abholung::datei)
        .containsExactly("e000.txt", "e001.txt");
  }

  @Test
  void uebergehtEntwuerfeVersteckteDateienVerzeichnisseUndSymlinks() throws IOException {
    Files.writeString(eingang.resolve("halb.txt.tmp"), "x");
    Files.writeString(eingang.resolve(".versteckt"), "x");
    Files.createDirectory(eingang.resolve("ordner"));
    var ziel = Files.writeString(verzeichnis.resolve("geheim.txt"), "geheim");
    Files.createSymbolicLink(eingang.resolve("link.txt"), ziel);

    assertThat(austausch.anstehend(KANAL, 10)).isEmpty();
  }

  @Test
  void anstehendNenntDieGroesseOhneZuLesen() throws IOException {
    Files.write(eingang.resolve("gross.txt"), new byte[101]);
    Files.write(eingang.resolve("passt.txt"), new byte[100]);

    assertThat(austausch.anstehend(KANAL, 10))
        .extracting(Abholung::datei, Abholung::groesse)
        .containsExactly(tuple("gross.txt", 101L), tuple("passt.txt", 100L));
  }

  @Test
  void lesenHoertEinByteHinterDerGrenzeAuf() throws IOException {
    Files.write(eingang.resolve("gewachsen.txt"), new byte[500]);
    var abholung = austausch.anstehend(KANAL, 10).getFirst();

    assertThat(austausch.lesen(KANAL, abholung, 100))
        .hasValueSatisfying(inhalt -> assertThat(inhalt).hasSize(101));
  }

  @Test
  void quelleIstGekuerztUndOhneSonderzeichen() throws IOException {
    var name = "a b;c" + "x".repeat(300);
    Files.writeString(eingang.resolve(name.substring(0, 200)), "x");

    var quelle = austausch.anstehend(KANAL, 10).getFirst().quelle();

    assertThat(quelle).startsWith("netzbetreiber/a_b_c").hasSize("netzbetreiber/".length() + 120);
  }

  @Test
  void erledigteUndAbgewieseneDateienVerlassenDenEingang() throws IOException {
    Files.writeString(eingang.resolve("ok.txt"), "x");
    Files.write(eingang.resolve("gross.txt"), new byte[200]);
    var abholungen = austausch.anstehend(KANAL, 10);

    austausch.abgewiesen(KANAL, abholungen.get(0));
    austausch.erledigt(KANAL, abholungen.get(1));

    assertThat(eingang).isEmptyDirectory();
    assertThat(dateien("erledigt")).singleElement().asString().endsWith("_ok.txt");
    assertThat(dateien("abgewiesen")).singleElement().asString().endsWith("_gross.txt");
  }

  @Test
  void verschwundeneDateiWirdStillUebergangen() throws IOException {
    var datei = Files.writeString(eingang.resolve("weg.txt"), "x");
    var abholung = austausch.anstehend(KANAL, 10).getFirst();
    Files.delete(datei);

    assertThat(austausch.lesen(KANAL, abholung, 100)).isEmpty();
    austausch.erledigt(KANAL, abholung);

    assertThat(dateien("erledigt")).isEmpty();
  }

  @Test
  void ablegenSchreibtDieDateiOhneEntwurfInDenAusgang() throws IOException {
    austausch.ablegen(KANAL, "UTILMD__a_b_20261123_1.txt", "UNB+'".getBytes(ISO_8859_1));
    austausch.ablegen(KANAL, "UTILMD__a_b_20261123_1.txt", "UNB+'".getBytes(ISO_8859_1));

    assertThat(dateien("ausgang")).containsExactly("UTILMD__a_b_20261123_1.txt");
    assertThat(verzeichnis.resolve("netzbetreiber/ausgang/UTILMD__a_b_20261123_1.txt"))
        .hasContent("UNB+'");
  }

  @ParameterizedTest
  @ValueSource(strings = {"../raus.txt", "a/b.txt", ".versteckt", "x.tmp", ""})
  void unzulaessigerDateinameWirdNichtAbgelegt(String name) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> austausch.ablegen(KANAL, name, new byte[1]));
  }

  @Test
  void eingangAlsVerweisAufEinenFremdenKanalWirdNichtGelesen() throws IOException {
    var fremd = Files.createDirectories(verzeichnis.resolve("anderer/eingang"));
    Files.writeString(fremd.resolve("fremd.txt"), "fremd");
    Files.delete(eingang);
    Files.createSymbolicLink(eingang, fremd);

    assertThatIllegalStateException().isThrownBy(() -> austausch.anstehend(KANAL, 10));
    assertThat(fremd.resolve("fremd.txt")).exists();
  }

  @Test
  void kanalAlsVerweisWirdNichtGelesen() throws IOException {
    var woanders = Files.createDirectories(verzeichnis.resolve("woanders/eingang"));
    Files.writeString(woanders.resolve("a.txt"), "A");
    Files.delete(eingang);
    Files.delete(verzeichnis.resolve("netzbetreiber"));
    Files.createSymbolicLink(verzeichnis.resolve("netzbetreiber"), woanders.getParent());

    assertThatIllegalStateException().isThrownBy(() -> austausch.anstehend(KANAL, 10));
  }

  @Test
  void entwurfAlsVerweisUeberschreibtNichtDasZiel() throws IOException {
    var opfer = Files.writeString(verzeichnis.resolve("opfer.txt"), "alt");
    var ausgang = Files.createDirectories(verzeichnis.resolve("netzbetreiber/ausgang"));
    Files.createSymbolicLink(ausgang.resolve("UTILMD__a_b_20261123_2.txt.tmp"), opfer);

    austausch.ablegen(KANAL, "UTILMD__a_b_20261123_2.txt", "UNB+'".getBytes(ISO_8859_1));

    assertThat(opfer).hasContent("alt");
    assertThat(ausgang.resolve("UTILMD__a_b_20261123_2.txt")).hasContent("UNB+'");
  }

  private List<String> dateien(String ordner) throws IOException {
    var pfad = verzeichnis.resolve("netzbetreiber").resolve(ordner);
    if (!Files.exists(pfad)) {
      return List.of();
    }
    try (var liste = Files.list(pfad)) {
      return liste.map(datei -> datei.getFileName().toString()).sorted().toList();
    }
  }
}
