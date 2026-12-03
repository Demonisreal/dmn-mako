package de.dmnsoftware.mako.pruefung;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
class PruefungModulIT {

  private static final Map<UUID, Nachrichtenrohling> ROHLINGE = new ConcurrentHashMap<>();

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(Instant.parse("2026-10-05T09:16:00Z"), ZoneOffset.UTC);
    }
  }

  private final JdbcClient jdbc;

  @Autowired
  PruefungModulIT(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @TestConfiguration
  static class Rohlinge {

    @Bean
    Nachrichten nachrichten() {
      return (mandant, nachricht) -> ROHLINGE.get(nachricht);
    }
  }

  @Test
  void gueltigeNachrichtErgibtAnerkennungUndErgebnis(Scenario scenario) {
    var eingang = gelesen(text(55078));

    scenario
        .publish(eingang)
        .andWaitForEventOfType(AntwortdateiZumVersand.class)
        .matching(antwort -> antwort.mandant().equals("demo"))
        .toArriveAndVerify(antwort -> {
          assertThat(antwort.aperaks())
              .singleElement()
              .extracting(aperak -> aperak.dokumentenname())
              .isEqualTo("312");
          assertThat(ergebnisse(eingang.interchange())).containsOnly("VERARBEITBAR");
          assertThat(antwortarten(eingang.interchange())).containsExactly("APERAK_312");
        });
  }

  @Test
  void ahbFehlerErgibtFehlermeldungMitVerstossImErgebnis(Scenario scenario) {
    var eingang =
        gelesen(
            text(55078)
                .replace("DTM+92:202610312300?+00:303'\n", "")
                .replace("UNT+23+1'", "UNT+22+1'"));

    scenario
        .publish(eingang)
        .andWaitForEventOfType(AntwortdateiZumVersand.class)
        .matching(antwort -> antwort.aperaks().getFirst().dokumentenname().equals("313"))
        .toArriveAndVerify(antwort -> {
          assertThat(ergebnisse(eingang.interchange())).containsOnly("AHB_FEHLER");
          var verstoesse =
              jdbc.sql(
                      "select verstoesse ->> 0 from pruefung.pruefergebnis where interchange_id = :id"
                          + " and nachricht_id is not null")
                  .param("id", eingang.interchange())
                  .query(String.class)
                  .single();
          assertThat(verstoesse).contains("PFLICHT_FEHLT").contains("Beginn zum");
        });
  }

  @Test
  void dasselbeEreignisZweimalErgibtEinErgebnis(Scenario scenario) {
    var eingang = gelesen(text(55080));

    scenario
        .publish(eingang)
        .andWaitForEventOfType(NachrichtGeprueft.class)
        .matching(geprueft -> geprueft.interchange().equals(eingang.interchange()))
        .toArrive();
    scenario
        .publish(eingang)
        .andWaitForStateChange(() -> ergebnisse(eingang.interchange()).size())
        .andVerify(anzahl -> assertThat(anzahl).isEqualTo(2));
  }

  private List<String> ergebnisse(UUID interchange) {
    return jdbc.sql("select ergebnis from pruefung.pruefergebnis where interchange_id = :id")
        .param("id", interchange)
        .query(String.class)
        .list();
  }

  private List<String> antwortarten(UUID interchange) {
    return jdbc.sql(
            """
            select a.art from pruefung.antwort a
            join pruefung.pruefergebnis p on p.id = a.pruefergebnis_id
            where p.interchange_id = :id
            """)
        .param("id", interchange)
        .query(String.class)
        .list();
  }

  private static InterchangeGelesen gelesen(String text) {
    try (var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(text.getBytes(StandardCharsets.ISO_8859_1)))) {
      var rohling = new Nachrichtensammler(leser).next();
      var id = UUID.randomUUID();
      ROHLINGE.put(id, rohling);
      return new InterchangeGelesen(
          UUID.randomUUID(),
          UUID.randomUUID(),
          "demo",
          Instant.parse("2026-10-05T09:16:00Z"),
          new Unb.Gelesen(leser.kopf(), leser.unb().segment()),
          false,
          List.of(
              new GeleseneNachricht(
                  id, 1, rohling.kopf().kennung(), rohling.kopf().referenz(), List.of())));
    }
  }

  private static String text(int pid) {
    try (var datei =
        PruefungModulIT.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi")) {
      return new String(datei.readAllBytes(), StandardCharsets.ISO_8859_1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
