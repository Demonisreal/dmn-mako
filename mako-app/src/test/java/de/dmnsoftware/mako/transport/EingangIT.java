package de.dmnsoftware.mako.transport;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import de.dmnsoftware.mako.transport.api.Eingangsdateien;
import de.dmnsoftware.mako.transport.internal.application.Ausgaenge;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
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
import org.springframework.test.context.TestPropertySource;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=demo",
      "mako.mandanten[0].marktpartner-ids[0]=9900000000003",
      "mako.mandanten[1].id=zweiter",
      "mako.mandanten[1].marktpartner-ids[0]=9900000000011"
    })
class EingangIT {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private final DateiAnnehmen annehmen;
  private final Eingangsdateien eingangsdateien;
  private final Ausgaenge ausgaenge;
  private final JdbcClient jdbc;

  @Autowired
  EingangIT(
      DateiAnnehmen annehmen,
      Eingangsdateien eingangsdateien,
      Ausgaenge ausgaenge,
      JdbcClient jdbc) {
    this.annehmen = annehmen;
    this.eingangsdateien = eingangsdateien;
    this.ausgaenge = ausgaenge;
    this.jdbc = jdbc;
  }

  @Test
  void angenommeneDateiWirdGespeichertUndGemeldet(Scenario scenario) {
    var inhalt = datei();

    scenario
        .stimulate(() -> annehmen.annehmen("demo", inhalt, "test").orElseThrow())
        .andWaitForEventOfType(DateiEmpfangen.class)
        .toArriveAndVerify((ereignis, eingang) -> {
          assertThat(ereignis.eingang()).isEqualTo(eingang);
          assertThat(ereignis.mandant()).isEqualTo("demo");
          assertThat(ereignis.empfangenUm()).isEqualTo(JETZT);
          assertThat(ereignis.groesse()).isEqualTo(inhalt.length);
          assertThat(ereignis.sha256()).hasSize(64).isLowerCase();
          assertThat(gelesen(eingang)).isEqualTo(inhalt);
          assertThat(
                  jdbc.sql("select status from transport.eingang where id = :id")
                      .param("id", eingang)
                      .query(String.class)
                      .single())
              .isEqualTo("EMPFANGEN");
        });
  }

  @Test
  void gleicheDateiZweimalErgibtNurEinenEingang() {
    var inhalt = datei();

    var erster = annehmen.annehmen("demo", inhalt, "test");
    var zweiter = annehmen.annehmen("demo", inhalt, "nochmal");

    assertThat(erster).isPresent();
    assertThat(zweiter).isEmpty();
    assertThat(anzahlEingaenge(inhalt)).isEqualTo(1);
  }

  @Test
  void gleicheDateiFuerEinenAnderenMandantenIstEinEigenerEingang() {
    var inhalt = datei();

    assertThat(annehmen.annehmen("demo", inhalt, "test")).isPresent();
    assertThat(annehmen.annehmen("zweiter", inhalt, "test")).isPresent();
    assertThat(anzahlEingaenge(inhalt)).isEqualTo(2);
  }

  @Test
  void unbekannterMandantWirdAbgewiesen() {
    var inhalt = datei();

    assertThatIllegalArgumentException()
        .isThrownBy(() -> annehmen.annehmen("fremd", inhalt, "test"));
    assertThat(anzahlEingaenge(inhalt)).isZero();
  }

  @Test
  void dateiZumVersandLandetImAusgang(Scenario scenario) {
    var auftrag = UUID.randomUUID();
    var inhalt = datei();

    scenario
        .publish(new DateiZumVersand(auftrag, "demo", "CONTRL__a_b_20261123_1.txt", inhalt))
        .andWaitForStateChange(() -> ausgang(auftrag, "dateiname"), name -> name != null)
        .andVerify(name -> {
          assertThat(name).isEqualTo("CONTRL__a_b_20261123_1.txt");
          assertThat(ausgang(auftrag, "status")).isEqualTo("BEREIT");
        });
  }

  @Test
  void auftragWirdNurEinmalAbgelegt() {
    var datei = new DateiZumVersand(UUID.randomUUID(), "demo", "x.txt", datei());

    assertThat(ausgaenge.anlegen(datei, JETZT)).isTrue();
    assertThat(ausgaenge.anlegen(datei, JETZT)).isFalse();
  }

  private byte[] gelesen(UUID eingang) {
    try (var eingabe = eingangsdateien.oeffnen(eingang)) {
      return eingabe.readAllBytes();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private int anzahlEingaenge(byte[] inhalt) {
    return jdbc.sql("select count(*) from transport.eingang where inhalt = :inhalt")
        .param("inhalt", inhalt)
        .query(Integer.class)
        .single();
  }

  private String ausgang(UUID auftrag, String spalte) {
    return jdbc.sql("select " + spalte + " from transport.ausgang where auftrag_id = :auftrag")
        .param("auftrag", auftrag)
        .query(String.class)
        .optional()
        .orElse(null);
  }

  private static byte[] datei() {
    return ("UNB+UNOC:3+"
            + HexFormat.of().formatHex(UUID.randomUUID().toString().getBytes(ISO_8859_1))
            + "'")
        .getBytes(ISO_8859_1);
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock testuhr() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }
}
