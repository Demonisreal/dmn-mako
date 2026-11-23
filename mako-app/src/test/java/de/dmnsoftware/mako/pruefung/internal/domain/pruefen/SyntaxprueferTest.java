package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturbefund;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturfehler;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturleser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SyntaxprueferTest {

  private final Syntaxpruefer pruefer = new Syntaxpruefer(Pruefumgebung.VERSION);

  @Test
  void vorgangMitNummerUndPruefidentifikator() {
    var ergebnis = pruefer.pruefe(Pruefumgebung.minimalnachricht(55078));

    assertThat(ergebnis.befunde()).isEmpty();
    assertThat(ergebnis.geschaeftsvorfaelle())
        .singleElement()
        .satisfies(vorfall -> {
          assertThat(vorfall.position()).isEqualTo(1);
          assertThat(vorfall.vorgangsnummer()).contains("V55078");
          assertThat(vorfall.pruefidentifikator()).contains("55078");
          assertThat(vorfall.instanz().ausloeser().segment().tag()).isEqualTo("IDE");
        });
  }

  @Test
  void msconsIstEinGeschaeftsvorfallOhneVorgangsnummer() {
    var ergebnis = pruefer.pruefe(Pruefumgebung.minimalnachricht(13017));

    assertThat(ergebnis.geschaeftsvorfaelle())
        .singleElement()
        .satisfies(vorfall -> {
          assertThat(vorfall.vorgangsnummer()).isEmpty();
          assertThat(vorfall.pruefidentifikator()).contains("13017");
          assertThat(vorfall.instanz()).isSameAs(ergebnis.baum().wurzel());
        });
  }

  @Test
  void fehlenderPruefidentifikatorAmVorgang() {
    var ergebnis =
        pruefer.pruefe(
            rohling(text(55078).replace("RFF+Z13:55078'\n", "").replace("UNT+23+1'", "UNT+22+1'")));

    assertThat(ergebnis.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.SEGMENT_FEHLT, 6, "RFF", 0, 0));
    assertThat(ergebnis.geschaeftsvorfaelle().getFirst().pruefidentifikator()).isEmpty();
  }

  @Test
  void unbekannterOderKaputterPruefidentifikator() {
    assertThat(
            pruefer
                .pruefe(rohling(text(55078).replace("RFF+Z13:55078", "RFF+Z13:99999")))
                .befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.WERT_NICHT_ERLAUBT, 12, "RFF", 2, 2));
    assertThat(
            pruefer
                .pruefe(rohling(text(55078).replace("RFF+Z13:55078", "RFF+Z13:5507X")))
                .befunde())
        .extracting(Strukturbefund::fehler)
        .contains(Strukturfehler.WERT_NICHT_ERLAUBT);
  }

  @Test
  void vorgangOhneNummer() {
    var ergebnis = pruefer.pruefe(rohling(text(55078).replace("IDE+24+V55078'", "IDE+24'")));

    assertThat(ergebnis.geschaeftsvorfaelle().getFirst().vorgangsnummer()).isEmpty();
  }

  @Test
  void zweiVorgaengeZaehlenAb1() {
    var text = text(55078);
    var vorgang = text.substring(text.indexOf("IDE+"), text.indexOf("UNT+"));
    var ergebnis =
        pruefer.pruefe(
            rohling(text.replace("UNT+23+1'", vorgang.replace("V55078", "V2") + "UNT+40+1'")));

    assertThat(ergebnis.geschaeftsvorfaelle())
        .extracting(Geschaeftsvorfall::position, vorfall -> vorfall.vorgangsnummer().orElseThrow())
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(1, "V55078"),
            org.assertj.core.groups.Tuple.tuple(2, "V2"));
  }

  @Test
  void ohneSchablonenGibtEsKeineGeschaeftsvorfaelle() {
    var aperak =
        text(55078)
            .replace("UNH+1+UTILMD:D:11A:UN:S2.2", "UNH+1+APERAK:D:07B:UN:2.2")
            .lines()
            .filter(zeile ->
                zeile.startsWith("UN") || zeile.startsWith("BGM") || zeile.startsWith("DTM+137"))
            .map(zeile ->
                zeile.startsWith("BGM")
                    ? "BGM+312+D1'"
                    : zeile.startsWith("UNT") ? "UNT+4+1'" : zeile)
            .reduce("", (links, zeile) -> links + zeile + "\n");

    assertThat(pruefer.pruefe(rohling(aperak)).geschaeftsvorfaelle()).isEmpty();
  }

  @Test
  void hoechstens99BefundeJeNachricht() {
    var fuellung = "ABC'".repeat(500);
    var ergebnis =
        pruefer.pruefe(rohling(text(55078).replace("UNT+23+1'", fuellung + "UNT+523+1'")));

    assertThat(ergebnis.befunde()).hasSize(Strukturleser.HOECHSTENS_BEFUNDE);
  }

  private static Nachrichtenrohling rohling(String text) {
    try (var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(text.getBytes(StandardCharsets.ISO_8859_1)))) {
      return new Nachrichtensammler(leser).next();
    }
  }

  private static String text(int pid) {
    try (var datei =
        SyntaxprueferTest.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi")) {
      return new String(datei.readAllBytes(), StandardCharsets.ISO_8859_1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
