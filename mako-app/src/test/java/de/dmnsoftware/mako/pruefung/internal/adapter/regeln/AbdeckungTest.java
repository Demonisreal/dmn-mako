package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.AusdruckParser;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungsausdruck;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Folge;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.GenauEines;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Oder;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Paketmerkmal;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Pruefbarkeit;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Und;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wirkung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeitbaustein;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Nachrichtenregeln;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class AbdeckungTest {

  private static final Path DOKUMENT = Path.of("../docs/pruefung/abdeckung.md");
  private static final Path ENTWURF = Path.of("target/abdeckung.md");

  @Test
  void abdeckungMdEntsprichtDenRegeln() throws IOException {
    var version =
        new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
            .lade(List.of("classpath*:regeln/"))
            .versionen()
            .getFirst();
    var erwartet = dokument(version);
    Files.writeString(ENTWURF, erwartet, StandardCharsets.UTF_8);

    assertThat(DOKUMENT)
        .as("docs/pruefung/abdeckung.md ist veraltet, neuer Stand in mako-app/" + ENTWURF)
        .exists();
    assertThat(Files.readString(DOKUMENT, StandardCharsets.UTF_8))
        .as("docs/pruefung/abdeckung.md ist veraltet, neuer Stand in mako-app/" + ENTWURF)
        .isEqualTo(erwartet);
  }

  private static String dokument(Formatversion version) {
    var text = new StringBuilder();
    text.append("# Abdeckung der AHB-Prüfung\n\n")
        .append("Regelstand `")
        .append(version.regelstand().verzeichnis())
        .append("`. Diese Datei erzeugt `AbdeckungTest` aus `regeln/`; der Test schlägt fehl,")
        .append(" wenn sie nicht zum Regelstand passt.\n\n")
        .append("- **Bedingungen:** verschiedene Bedingungsnummern, die die Schablone nutzt,")
        .append(" mit aufgelösten Zeitbausteinen und Paketvoraussetzungen.\n")
        .append("- **maschinell / extern / nicht prüfbar:** Prüfbarkeit laut `bedingungen.yaml`;")
        .append(" Hinweise ([500]–[899]) zählen extra und sind nie Teil einer Voraussetzung.\n")
        .append("- **Zeilen mit Bedingung:** Status- und Operandenangaben mit Ausdruck.")
        .append(" Vollständig heißt: jede Bedingung der Zeile ist maschinell prüfbar.")
        .append(" Teilweise: mindestens eine, aber nicht alle. Nicht: keine.\n")
        .append("- Was extern oder nicht prüfbar ist, ergibt nie einen Fehler, sondern steht im")
        .append(" Prüfergebnis unter `nicht_geprueft`.\n\n")
        .append(
            "| Typ | PID | Name | Bedingungen | maschinell | extern | nicht prüfbar | Hinweise |")
        .append(" Zeilen mit Bedingung | vollständig | teilweise | nicht |\n")
        .append("|---|---|---|---|---|---|---|---|---|---|---|---|\n");
    for (var typ : List.of("UTILMD", "MSCONS")) {
      var regeln = version.regeln(typ).orElseThrow();
      regeln.schablonen().values().stream()
          .sorted(Comparator.comparing(schablone -> schablone.pid().nummer()))
          .forEach(schablone -> text.append(zeile(typ, regeln, schablone)));
    }
    return text.toString();
  }

  private static String zeile(String typ, Nachrichtenregeln regeln, Pruefschablone schablone) {
    var ausdruecke = ausdruecke(schablone).toList();
    Set<BedingungsId> alle = new TreeSet<>(Comparator.comparingInt(BedingungsId::nummer));
    int vollstaendig = 0;
    int teilweise = 0;
    int nicht = 0;
    for (var ausdruck : ausdruecke) {
      var ids = bedingungen(AusdruckParser.lies(ausdruck), regeln);
      alle.addAll(ids);
      var geprueft = ids.stream().filter(id -> !hinweis(id, regeln)).toList();
      long maschinell = geprueft.stream().filter(id -> maschinell(id, regeln)).count();
      if (maschinell == geprueft.size()) {
        vollstaendig++;
      } else if (maschinell > 0) {
        teilweise++;
      } else {
        nicht++;
      }
    }
    long hinweise = alle.stream().filter(id -> hinweis(id, regeln)).count();
    long maschinell =
        alle.stream().filter(id -> !hinweis(id, regeln) && maschinell(id, regeln)).count();
    long extern =
        alle.stream()
            .filter(id -> pruefbarkeit(id, regeln) == Pruefbarkeit.EXTERN && !hinweis(id, regeln))
            .count();
    long ohne = alle.size() - hinweise - maschinell - extern;
    return String.join(
            " | ",
            "| " + typ,
            schablone.pid().alsText(),
            schablone.name(),
            Integer.toString(alle.size()),
            Long.toString(maschinell),
            Long.toString(extern),
            Long.toString(ohne),
            Long.toString(hinweise),
            Integer.toString(ausdruecke.size()),
            Integer.toString(vollstaendig),
            Integer.toString(teilweise),
            Integer.toString(nicht))
        + " |\n";
  }

  private static Stream<String> ausdruecke(Pruefschablone schablone) {
    var status =
        Stream.concat(
            schablone.gruppen().stream().flatMap(gruppe -> gruppe.status().stream()),
            schablone.segmente().stream().flatMap(segment -> segment.status().stream()));
    var operanden =
        schablone.segmente().stream()
            .flatMap(segment -> segment.elemente().stream())
            .flatMap(element ->
                Stream.concat(
                    element.operanden().stream(),
                    element.codes().stream().map(code -> code.angabe())));
    return Stream.concat(
            status.map(angabe -> angabe.ausdruck()), operanden.map(angabe -> angabe.ausdruck()))
        .filter(ausdruck -> !ausdruck.isEmpty());
  }

  private static List<BedingungsId> bedingungen(
      Bedingungsausdruck ausdruck, Nachrichtenregeln regeln) {
    List<BedingungsId> ids = new ArrayList<>();
    sammle(ausdruck, regeln, ids);
    return ids.stream().distinct().toList();
  }

  private static void sammle(
      Bedingungsausdruck ausdruck, Nachrichtenregeln regeln, List<BedingungsId> ids) {
    switch (ausdruck) {
      case BedingungsId id -> ids.add(id);
      case Zeitbaustein baustein -> sammle(regeln.katalog().zeitbaustein(baustein), regeln, ids);
      case Paketmerkmal merkmal ->
          sammle(regeln.katalog().paketvoraussetzung(merkmal), regeln, ids);
      case Und(var teile) -> teile.forEach(teil -> sammle(teil, regeln, ids));
      case Oder(var teile) -> teile.forEach(teil -> sammle(teil, regeln, ids));
      case GenauEines(var teile) -> teile.forEach(teil -> sammle(teil, regeln, ids));
      case Folge(var teile) -> teile.forEach(teil -> sammle(teil, regeln, ids));
    }
  }

  private static boolean hinweis(BedingungsId id, Nachrichtenregeln regeln) {
    return regeln.bedingungen().get(id).wirkung() == Wirkung.HINWEIS;
  }

  private static boolean maschinell(BedingungsId id, Nachrichtenregeln regeln) {
    return pruefbarkeit(id, regeln) == Pruefbarkeit.JA;
  }

  private static Pruefbarkeit pruefbarkeit(BedingungsId id, Nachrichtenregeln regeln) {
    return regeln.bedingungen().get(id).pruefbarkeit();
  }
}
