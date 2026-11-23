package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.pruefung.internal.domain.version.Regelwerk;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

public final class Regelkopie {

  private final Path wurzel;
  private final Path verzeichnis;

  private Regelkopie(Path wurzel, Path verzeichnis) {
    this.wurzel = wurzel;
    this.verzeichnis = verzeichnis;
  }

  public static Regelkopie von(Path wurzel, String name) {
    var ziel = wurzel.resolve(name);
    try (var dateien = Files.walk(quelle())) {
      for (var datei : dateien.toList()) {
        var relativ = quelle().relativize(datei);
        if (Files.isDirectory(datei)) {
          Files.createDirectories(ziel.resolve(relativ.toString()));
        } else {
          Files.copy(datei, ziel.resolve(relativ.toString()));
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return new Regelkopie(wurzel, ziel);
  }

  public Regelkopie ersetze(String relativ, String alt, String neu) {
    var datei = verzeichnis.resolve(relativ);
    var inhalt = lies(datei);
    assertThat(inhalt).as(relativ).contains(alt);
    schreibe(datei, inhalt.replace(alt, neu));
    return this;
  }

  Regelkopie ersetzeErstes(String relativ, String alt, String neu) {
    var datei = verzeichnis.resolve(relativ);
    var inhalt = lies(datei);
    int stelle = inhalt.indexOf(alt);
    assertThat(stelle).as(relativ + " enthält " + alt).isNotNegative();
    schreibe(datei, inhalt.substring(0, stelle) + neu + inhalt.substring(stelle + alt.length()));
    return this;
  }

  Regelkopie ersetzeNach(String relativ, String marke, String alt, String neu) {
    var datei = verzeichnis.resolve(relativ);
    var inhalt = lies(datei);
    int beginn = inhalt.indexOf(marke);
    int stelle = inhalt.indexOf(alt, beginn);
    assertThat(beginn).as(relativ + " enthält " + marke).isNotNegative();
    assertThat(stelle).as(relativ + " enthält nach " + marke + " " + alt).isNotNegative();
    schreibe(datei, inhalt.substring(0, stelle) + neu + inhalt.substring(stelle + alt.length()));
    return this;
  }

  Regelkopie schreibe(String relativ, String inhalt) {
    schreibe(verzeichnis.resolve(relativ), inhalt);
    return this;
  }

  Regelkopie loesche(String relativ) {
    try {
      Files.delete(verzeichnis.resolve(relativ));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return this;
  }

  public String wurzelmuster() {
    return wurzel.toUri().toString();
  }

  Regelwerk lade() {
    return lade(List.of(wurzelmuster()));
  }

  public static Regelwerk lade(List<String> wurzeln) {
    return new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
        .lade(new ArrayList<>(wurzeln));
  }

  private static Path quelle() {
    try {
      return Path.of(Regelkopie.class.getResource("/regeln/2026-10-01/formatversion.yaml").toURI())
          .getParent();
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String lies(Path datei) {
    try {
      return Files.readString(datei, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void schreibe(Path datei, String inhalt) {
    try {
      Files.writeString(datei, inhalt, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
