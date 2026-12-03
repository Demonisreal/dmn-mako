package de.dmnsoftware.mako.transport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.transport.internal.application.DateienAbholen;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@MakoIT
class DateisystemAustauschIT {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  private static final MarktpartnerId NETZBETREIBER =
      new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  private static final Path AUSTAUSCH = verzeichnis();

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }
  }

  private final DateienAbholen abholen;
  private final JdbcClient jdbc;

  @Autowired
  DateisystemAustauschIT(DateienAbholen abholen, JdbcClient jdbc) {
    this.abholen = abholen;
    this.jdbc = jdbc;
  }

  @DynamicPropertySource
  static void austausch(DynamicPropertyRegistry eigenschaften) {
    eigenschaften.add("mako.mandanten[0].id", WIR::id);
    eigenschaften.add("mako.mandanten[0].marktpartner-ids[0]", WIR::id);
    eigenschaften.add("mako.eingang.hoechstgroesse", () -> "64KB");
    eigenschaften.add("mako.transport.verzeichnis", AUSTAUSCH::toString);
    eigenschaften.add("mako.transport.takt", () -> "1h");
    eigenschaften.add("mako.transport.budget-je-takt", () -> "128KB");
    eigenschaften.add("mako.transport.kanaele[0].name", () -> "netzbetreiber");
    eigenschaften.add("mako.transport.kanaele[0].mandant", WIR::id);
    eigenschaften.add("mako.transport.kanaele[0].absender[0]", NETZBETREIBER::id);
    eigenschaften.add("mako.transport.kanaele[1].name", () -> "fremd");
    eigenschaften.add("mako.transport.kanaele[1].mandant", WIR::id);
    eigenschaften.add("mako.transport.kanaele[1].absender[0]", () -> "9900000000045");
  }

  @BeforeEach
  void verzeichnisLeeren() throws IOException {
    try (var pfade = Files.walk(AUSTAUSCH)) {
      pfade
          .sorted(Comparator.reverseOrder())
          .filter(pfad -> !pfad.equals(AUSTAUSCH))
          .forEach(DateisystemAustauschIT::loeschen);
    }
  }

  @Test
  void dateiAusDemKanalWirdAbgeholtBeantwortetUndDieAntwortAbgelegt() throws IOException {
    einlegen("netzbetreiber", "anmeldung.txt", datei(51, 61));

    assertThat(abholen.abholen()).isEqualTo(1);

    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> dateien("netzbetreiber", "ausgang").size() == 1);
    assertThat(dateien("netzbetreiber", "eingang")).isEmpty();
    assertThat(dateien("netzbetreiber", "erledigt"))
        .singleElement()
        .asString()
        .endsWith("_anmeldung.txt");
    assertThat(jdbc.sql("select quelle from transport.eingang").query(String.class).single())
        .isEqualTo("netzbetreiber/anmeldung.txt");
    var antwort = dateien("netzbetreiber", "ausgang").getFirst();
    assertThat(antwort).startsWith("APERAK__" + WIR.id() + "_" + NETZBETREIBER.id() + "_");
    try (var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(
                Files.readAllBytes(AUSTAUSCH.resolve("netzbetreiber/ausgang").resolve(antwort))))) {
      assertThat(leser.kopf().absender()).isEqualTo(WIR);
      assertThat(leser.kopf().empfaenger()).isEqualTo(NETZBETREIBER);
    }
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() ->
            jdbc.sql(
                        """
                        select count(*) from edifact.interchange
                        where richtung = 'AUSGANG' and versendet_um is not null
                        """)
                    .query(Integer.class)
                    .single()
                == 1);
    assertThat(jdbc.sql("select status from transport.ausgang").query(String.class).single())
        .isEqualTo("VERSENDET");
  }

  @Test
  void fremderAbsenderVerbrauchtDieReferenzNichtUndBekommtKeineAntwort() throws IOException {
    einlegen("fremd", "gefaelscht.txt", datei(52, 62));
    abholen.abholen();

    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> klaerfaelle().contains("ABSENDER_NICHT_IM_KANAL"));
    assertThat(
            jdbc.sql("select status, absender, referenz from edifact.interchange")
                .query()
                .singleRow())
        .containsEntry("status", "ABGEBROCHEN")
        .containsEntry("absender", null)
        .containsEntry("referenz", null);

    einlegen("netzbetreiber", "echt.txt", datei(52, 63));
    abholen.abholen();

    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> dateien("netzbetreiber", "ausgang").size() == 1);
    assertThat(dateien("netzbetreiber", "ausgang").getFirst()).startsWith("APERAK__");
    assertThat(dateien("fremd", "ausgang")).isEmpty();
    assertThat(
            jdbc.sql(
                    "select status from edifact.interchange where richtung = 'EINGANG' order by erfasst_um")
                .query(String.class)
                .list())
        .containsExactly("ABGEBROCHEN", "GELESEN");
  }

  @Test
  void zuGrosseDateiWirdAbgewiesenUndIstEinKlaerfall() throws IOException {
    einlegen("netzbetreiber", "gross.txt", new byte[65 * 1024]);

    abholen.abholen();

    assertThat(dateien("netzbetreiber", "abgewiesen"))
        .singleElement()
        .asString()
        .endsWith("_gross.txt");
    assertThat(jdbc.sql("select status, inhalt, sha256 from transport.eingang").query().singleRow())
        .containsEntry("status", "ZU_GROSS")
        .containsEntry("inhalt", null)
        .containsEntry("sha256", null);
    await().atMost(Duration.ofSeconds(20)).until(() -> klaerfaelle().contains("DATEI_ZU_GROSS"));
  }

  @Test
  void jeTaktHoechstensSovielWieDasBudgetErlaubt() throws IOException {
    for (byte i = 1; i <= 3; i++) {
      var inhalt = new byte[64 * 1024];
      Arrays.fill(inhalt, i);
      einlegen("netzbetreiber", "voll" + i + ".txt", inhalt);
    }

    assertThat(abholen.abholen()).isEqualTo(2);
    assertThat(dateien("netzbetreiber", "eingang")).containsExactly("voll3.txt");
    assertThat(abholen.abholen()).isEqualTo(1);
  }

  @Test
  void volleKanaeleHungernDieUebrigenNichtAus() throws IOException {
    for (byte i = 1; i <= 4; i++) {
      var inhalt = new byte[64 * 1024];
      Arrays.fill(inhalt, i);
      einlegen("netzbetreiber", "voll" + i + ".txt", inhalt);
    }
    einlegen("fremd", "klein.txt", datei(55, 66));

    abholen.abholen();
    abholen.abholen();

    assertThat(dateien("fremd", "eingang")).isEmpty();
  }

  @Test
  void verweisInEinemKanalHaeltDieAnderenNichtAuf() throws IOException {
    var woanders = Files.createTempDirectory("mako-woanders-");
    Files.createDirectories(AUSTAUSCH.resolve("netzbetreiber"));
    Files.createSymbolicLink(AUSTAUSCH.resolve("netzbetreiber/eingang"), woanders);
    einlegen("fremd", "fremd.txt", datei(54, 65));

    assertThat(abholen.abholen()).isEqualTo(1);
    assertThat(dateien("fremd", "erledigt")).singleElement().asString().endsWith("_fremd.txt");
  }

  @Test
  void dieselbeDateiZweimalErgibtEinenEingang() throws IOException {
    var inhalt = datei(53, 64);
    einlegen("netzbetreiber", "erst.txt", inhalt);
    abholen.abholen();
    einlegen("netzbetreiber", "nochmal.txt", inhalt);

    abholen.abholen();

    assertThat(jdbc.sql("select count(*) from transport.eingang").query(Integer.class).single())
        .isEqualTo(1);
    assertThat(dateien("netzbetreiber", "erledigt")).hasSize(2);
  }

  private byte[] datei(long interchange, long nachricht) {
    var nachrichten = new Eingangsnachrichten(new Testkennungen(nachricht), JETZT);
    return new Testinterchange(new Testkennungen(interchange), JETZT)
        .bytes(NETZBETREIBER, WIR, nachrichten.gueltig(55078, NETZBETREIBER, WIR));
  }

  private List<String> klaerfaelle() {
    return jdbc.sql("select ursache from klaerfall.klaerfall").query(String.class).list();
  }

  private static void einlegen(String kanal, String name, byte[] inhalt) throws IOException {
    var eingang = Files.createDirectories(AUSTAUSCH.resolve(kanal).resolve("eingang"));
    Files.write(eingang.resolve(name), inhalt);
  }

  private static List<String> dateien(String kanal, String ordner) throws IOException {
    var pfad = AUSTAUSCH.resolve(kanal).resolve(ordner);
    if (!Files.exists(pfad)) {
      return List.of();
    }
    try (var liste = Files.list(pfad)) {
      return liste.map(datei -> datei.getFileName().toString()).sorted().toList();
    }
  }

  private static void loeschen(Path pfad) {
    try {
      Files.delete(pfad);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Path verzeichnis() {
    try {
      return Files.createTempDirectory("mako-austausch-");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
