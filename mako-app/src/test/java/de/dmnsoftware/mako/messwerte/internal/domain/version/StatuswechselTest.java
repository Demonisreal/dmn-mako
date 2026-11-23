package de.dmnsoftware.mako.messwerte.internal.domain.version;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class StatuswechselTest {

  private record Zeile(boolean zulaessig, Set<String> pflichtangaben, String quelle) {}

  @Test
  void jederWechselEntsprichtDerMatrix() throws IOException {
    var matrix = matrix();
    var geprueft = 0;

    for (var von : vorwerte()) {
      for (var nach : Messwertstatus.values()) {
        var schluessel = von.map(Enum::name).orElse("ohne") + ";" + nach.name();
        var zeile = matrix.get(schluessel);
        var wechsel = new Statuswechsel(von, nach);

        assertThat(zeile).as("Zeile %s fehlt in statuswechsel.csv", schluessel).isNotNull();
        assertThat(wechsel.zulaessig())
            .as(schluessel + " " + zeile.quelle())
            .isEqualTo(zeile.zulaessig());
        assertThat(new TreeSet<>(wechsel.pflichtangaben()))
            .as(schluessel + " " + zeile.quelle())
            .containsExactlyElementsOf(zeile.pflichtangaben());
        geprueft++;
      }
    }

    assertThat(matrix).hasSize(geprueft);
  }

  @Test
  void aufVorlaeufigWirdNurOhneVorwertGewechselt() {
    assertThat(vorwerte())
        .filteredOn(von -> new Statuswechsel(von, Messwertstatus.VORLAEUFIG).zulaessig())
        .containsExactly(Optional.empty());
  }

  private static List<Optional<Messwertstatus>> vorwerte() {
    var vorwerte = new ArrayList<Optional<Messwertstatus>>();
    vorwerte.add(Optional.empty());
    Arrays.stream(Messwertstatus.values()).map(Optional::of).forEach(vorwerte::add);
    return vorwerte;
  }

  private static Map<String, Zeile> matrix() throws IOException {
    try (InputStream csv =
        StatuswechselTest.class.getResourceAsStream("/messwerte/statuswechsel.csv")) {
      var zeilen = new HashMap<String, Zeile>();
      new String(csv.readAllBytes(), StandardCharsets.UTF_8)
          .lines()
          .skip(1)
          .map(zeile -> zeile.split(";", -1))
          .forEach(spalten -> {
            var pflicht =
                spalten[3].isEmpty()
                    ? new TreeSet<String>()
                    : new TreeSet<>(List.of(spalten[3].split(" ")));
            var vorher =
                zeilen.put(
                    spalten[0] + ";" + spalten[1],
                    new Zeile(spalten[2].equals("ja"), pflicht, spalten[4]));
            assertThat(vorher).as("doppelt: %s;%s", spalten[0], spalten[1]).isNull();
          });
      return zeilen;
    }
  }
}
