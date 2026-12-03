package de.dmnsoftware.simulator.app;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
class SimulatorRestTest {

  private static final Testkennungen KENNUNGEN = new Testkennungen(71);
  private static final String NETZBETREIBER = KENNUNGEN.codenummer().id();
  private static final String WIR = KENNUNGEN.codenummer().id();
  private static final String FREMD = KENNUNGEN.codenummer().id();
  private static final String MALO = KENNUNGEN.malo().id();
  private static final Path AUSTAUSCH = verzeichnis();

  private final MockMvcTester mvc;
  private final Verhalten verhalten;

  @Autowired
  SimulatorRestTest(MockMvcTester mvc, Verhalten verhalten) {
    this.mvc = mvc;
    this.verhalten = verhalten;
  }

  @DynamicPropertySource
  static void simulator(DynamicPropertyRegistry eigenschaften) {
    eigenschaften.add("simulator.netzgebiet.netzbetreiber", () -> NETZBETREIBER);
    eigenschaften.add("simulator.netzgebiet.marktlokationen[0].id", () -> MALO);
    eigenschaften.add("simulator.netzgebiet.marktlokationen[0].lieferant", () -> WIR);
    eigenschaften.add("simulator.netzgebiet.marktlokationen[0].seit", () -> "2025-01-01");
    eigenschaften.add("simulator.austausch.verzeichnis", AUSTAUSCH::toString);
    eigenschaften.add("simulator.austausch.takt", () -> "1h");
    eigenschaften.add("simulator.austausch.erreichbar[0]", () -> WIR);
  }

  @Test
  void verhaltenLaesstSichUmschalten() {
    assertThat(
            mvc.put()
                .uri("/verhalten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"anmeldung": "ABLEHNEN", "ablehnungscode": "A02", "altlieferant": "SCHWEIGEN"}
                    """))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.anmeldung")
        .isEqualTo("ABLEHNEN");
    assertThat(verhalten.anmeldung()).isEqualTo(new Antwortmodus.Ablehnen(Ablehnungscode.A02));

    mvc.put()
        .uri("/verhalten")
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            """
            {"anmeldung": "NORMAL", "altlieferant": "ZUSTIMMEN"}
            """)
        .exchange();
  }

  @Test
  void widerspruchLaesstSichUebergehenUndWiederBeachten() {
    assertThat(
            mvc.put()
                .uri("/verhalten")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"widerspruch\": \"UEBERGEHEN\"}"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.widerspruch")
        .isEqualTo("UEBERGEHEN");
    assertThat(verhalten.widerspruch()).isEqualTo(Widerspruchsmodus.UEBERGEHEN);

    assertThat(mvc.get().uri("/verhalten"))
        .bodyJson()
        .extractingPath("$.widerspruch")
        .isEqualTo("UEBERGEHEN");

    mvc.put()
        .uri("/verhalten")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"widerspruch\": \"BEACHTEN\"}")
        .exchange();
    assertThat(verhalten.widerspruch()).isEqualTo(Widerspruchsmodus.BEACHTEN);
  }

  @Test
  void fremdanmeldungLegtDieBeendigungsanfrageInUnserenEingang() throws IOException {
    assertThat(
            mvc.post()
                .uri("/szenarien/fremdanmeldung")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"malo": "%s", "beginn": "2026-12-15", "lieferant": "%s"}
                    """
                        .formatted(MALO, FREMD)))
        .hasStatus(202)
        .bodyJson()
        .extractingPath("$.dateien")
        .isEqualTo(1);
    try (var eingang = Files.list(AUSTAUSCH.resolve("eingang"))) {
      assertThat(eingang.map(datei -> datei.getFileName().toString()))
          .singleElement()
          .asString()
          .startsWith("UTILMD__" + NETZBETREIBER + "_" + WIR + "_");
    }
  }

  @Test
  void fremdanmeldungOhneMaloIstUngueltig() {
    assertThat(
            mvc.post()
                .uri("/szenarien/fremdanmeldung")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"beginn\": \"2026-12-15\"}"))
        .hasStatus(400);
  }

  private static Path verzeichnis() {
    try {
      return Files.createTempDirectory("mako-simulator-");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
