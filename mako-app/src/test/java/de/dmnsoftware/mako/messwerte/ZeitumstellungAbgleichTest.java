package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

class ZeitumstellungAbgleichTest {

  private static final Path AHB_TABELLE =
      Path.of("../mako-kalender/src/test/resources/zeitumstellung-strom.csv");
  private static final String AF_TABELLE = "/regeln/2026-10-01/gemeinsam/zeit.yaml";
  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  @Test
  void ahbUndAllgemeineFestlegungenNennenImGemeinsamenZeitraumDieselbenTage() throws IOException {
    var ahb = new TreeMap<LocalDate, Integer>();
    for (var spalten : ahbZeilen()) {
      ahb.put(LocalDate.parse(spalten[0]), Integer.parseInt(spalten[4]));
    }
    var af = new TreeMap<LocalDate, Integer>();
    for (var abschnitt : abschnitte()) {
      af.put(umstellungstag(abschnitt), abschnitt.get("sommerzeit").asBoolean() ? 92 : 100);
    }
    var gemeinsam = af.subMap(ahb.firstKey(), true, ahb.lastKey(), true);

    assertThat(af.firstKey()).isBeforeOrEqualTo(ahb.firstKey());
    assertThat(af.lastKey()).isAfterOrEqualTo(ahb.lastKey());
    assertThat(ahb).isEqualTo(gemeinsam);
  }

  @Test
  void umstellungLiegtImUebertragungszeitraumDesTages() throws IOException {
    var umstellungen = new TreeMap<LocalDate, Instant>();
    for (var abschnitt : abschnitte()) {
      umstellungen.put(umstellungstag(abschnitt), Instant.parse(abschnitt.get("von").asString()));
    }

    for (var spalten : ahbZeilen()) {
      assertThat(umstellungen.get(LocalDate.parse(spalten[0])))
          .as(spalten[0])
          .isAfter(Instant.parse(spalten[2]))
          .isBefore(Instant.parse(spalten[3]));
    }
  }

  private static LocalDate umstellungstag(JsonNode abschnitt) {
    return LocalDate.ofInstant(Instant.parse(abschnitt.get("von").asString()), DEUTSCHE_ZEIT);
  }

  private static List<String[]> ahbZeilen() throws IOException {
    return Files.readAllLines(AHB_TABELLE, StandardCharsets.UTF_8).stream()
        .skip(1)
        .map(zeile -> zeile.split(";", -1))
        .toList();
  }

  private static JsonNode abschnitte() throws IOException {
    try (InputStream zeit = ZeitumstellungAbgleichTest.class.getResourceAsStream(AF_TABELLE)) {
      return new YAMLMapper().readTree(zeit).get("zeittabelle").get("abschnitte");
    }
  }
}
