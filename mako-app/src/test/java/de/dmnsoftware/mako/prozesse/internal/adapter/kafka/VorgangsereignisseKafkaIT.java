package de.dmnsoftware.mako.prozesse.internal.adapter.kafka;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.transport.internal.application.DateiAnnehmen;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

@MakoIT
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class VorgangsereignisseKafkaIT {

  private static final KafkaContainer KAFKA =
      new KafkaContainer(
              DockerImageName.parse(
                      "apache/kafka-native:4.4.0@sha256:11fde816adf384402de9f3e57aeaf2c3722ba0671610247817688d07441714b4")
                  .asCompatibleSubstituteFor("apache/kafka-native"))
          .withCreateContainerCmdModifier(
              cmd -> cmd.withName("mako-it-kafka-" + UUID.randomUUID()));

  static {
    KAFKA.start();
    try (var verwaltung =
        Admin.create(
            Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
      verwaltung
          .createTopics(List.of(new NewTopic(VorgangsereignisseNachKafka.THEMA, 1, (short) 1)))
          .all()
          .get();
    } catch (InterruptedException | ExecutionException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String MANDANT = "9900000000011";

  private final ApplicationEventPublisher ereignisse;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final LieferbeginnAnlegen anlegen;
  private final DateiAnnehmen annehmen;
  private final ProducerFactory<?, ?> produzenten;

  @Autowired
  VorgangsereignisseKafkaIT(
      ApplicationEventPublisher ereignisse,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      LieferbeginnAnlegen anlegen,
      DateiAnnehmen annehmen,
      ProducerFactory<?, ?> produzenten) {
    this.ereignisse = ereignisse;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
    this.anlegen = anlegen;
    this.annehmen = annehmen;
    this.produzenten = produzenten;
  }

  @DynamicPropertySource
  static void kafka(DynamicPropertyRegistry eigenschaften) {
    eigenschaften.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    eigenschaften.add("mako.mandanten[0].id", () -> MANDANT);
    eigenschaften.add("mako.mandanten[0].marktpartner-ids[0]", () -> MANDANT);
    eigenschaften.add("spring.modulith.events.externalization.enabled", () -> "true");
    eigenschaften.add("spring.kafka.producer.properties.max.block.ms", () -> "2000");
    eigenschaften.add("spring.kafka.producer.properties.request.timeout.ms", () -> "1000");
    eigenschaften.add("spring.kafka.producer.properties.delivery.timeout.ms", () -> "2000");
    eigenschaften.add("mako.ereignisse.neuzustellung.takt", () -> "1s");
    eigenschaften.add("mako.ereignisse.neuzustellung.alter", () -> "1s");
    eigenschaften.add("mako.ereignisse.neuzustellung.grundabstand", () -> "1s");
  }

  @Test
  void beideEreignisseLandenMitDemVorgangAlsSchluesselImVertragsformat() {
    veroeffentlichen(Vorgangsbeispiele.GESTARTET);
    veroeffentlichen(Vorgangsbeispiele.ABGESCHLOSSEN);

    var datensaetze = empfangen(Vorgangsbeispiele.VORGANG.toString(), 2);

    assertThat(datensaetze)
        .extracting(ConsumerRecord::key)
        .containsOnly(Vorgangsbeispiele.VORGANG.toString());
    assertThat(datensaetze)
        .extracting(datensatz -> JSON.readTree(datensatz.value()))
        .containsExactlyInAnyOrder(
            VorgangsereignisseVertragTest.vertrag("vorgang-gestartet.json"),
            VorgangsereignisseVertragTest.vertrag("vorgang-abgeschlossen.json"));
  }

  @Test
  void ereignisAusDerAusfallzeitKommtNachDerNeuzustellungAn() {
    var vorgang = UUID.randomUUID();
    var ereignis = UUID.randomUUID();
    var docker = KAFKA.getDockerClient();
    docker.pauseContainerCmd(KAFKA.getContainerId()).exec();
    try {
      veroeffentlichen(
          new VorgangGestartet(
              ereignis,
              "9900000000011",
              vorgang,
              Vorgangsart.LIEFERENDE,
              "51238696781",
              LocalDate.of(2026, 12, 1),
              Instant.parse("2026-11-24T09:00:00Z")));
      await()
          .atMost(Duration.ofSeconds(30))
          .until(() ->
              jdbc.sql(
                          """
                          select count(*) from ereignisse.event_publication
                          where status = 'FAILED' and serialized_event like :vorgang
                          """)
                      .param("vorgang", "%" + vorgang + "%")
                      .query(Long.class)
                      .single()
                  == 1);
    } finally {
      docker.unpauseContainerCmd(KAFKA.getContainerId()).exec();
    }

    assertThat(empfangen(vorgang.toString(), 1))
        .extracting(datensatz -> JSON.readTree(datensatz.value()).get("ereignis").asString())
        .containsOnly(ereignis.toString());
  }

  @Test
  void langerAusfallGibtDieExternalisierungNichtNachFuenfVersuchenAuf() {
    var vorgang = UUID.randomUUID();
    var docker = KAFKA.getDockerClient();
    docker.pauseContainerCmd(KAFKA.getContainerId()).exec();
    try {
      veroeffentlichen(
          new VorgangGestartet(
              UUID.randomUUID(),
              "9900000000011",
              vorgang,
              Vorgangsart.LIEFERBEGINN,
              "51238696781",
              LocalDate.of(2026, 12, 1),
              Instant.parse("2026-11-24T09:00:00Z")));
      await().atMost(Duration.ofSeconds(120)).until(() -> versuche(vorgang) > 5);
      assertThat(jdbc.sql("select count(*) from ereignisse.aufgegeben").query(Long.class).single())
          .isZero();
    } finally {
      docker.unpauseContainerCmd(KAFKA.getContainerId()).exec();
    }

    assertThat(empfangen(vorgang.toString(), 1)).hasSize(1);
  }

  @Test
  void eingangWirdWaehrendDesAusfallsVerarbeitet() throws IOException {
    var vorgang =
        Mandantenkontext.mit(
            MANDANT,
            () ->
                anlegen.anlegen(
                    new Anmeldung(
                        "51238696781",
                        "9900000000029",
                        LocalDate.of(2026, 11, 1),
                        Wechselgrund.WECHSEL,
                        Kundenart.HAUSHALT,
                        "K1",
                        Testnachrichten.KUNDE,
                        Testnachrichten.ANSCHRIFT,
                        Optional.empty(),
                        Testnachrichten.BILANZKREIS)));
    var nummer =
        jdbc.sql("select vorgangsnummer from prozesse.vorgang where id = :id")
            .param("id", vorgang)
            .query(String.class)
            .single();
    byte[] bestaetigung;
    try (var datei = getClass().getResourceAsStream("/pruefung/nachrichten/55002.edi")) {
      bestaetigung =
          new String(datei.readAllBytes(), ISO_8859_1)
              .replace("RFF+TN:A55001", "RFF+TN:" + nummer)
              .getBytes(ISO_8859_1);
    }
    var docker = KAFKA.getDockerClient();
    docker.pauseContainerCmd(KAFKA.getContainerId()).exec();
    produzenten.reset();
    try {
      for (int i = 0; i < 30; i++) {
        veroeffentlichen(
            new VorgangGestartet(
                UUID.randomUUID(),
                MANDANT,
                UUID.randomUUID(),
                Vorgangsart.LIEFERENDE,
                "51238696781",
                LocalDate.of(2026, 12, 1),
                Instant.parse("2026-11-24T09:00:00Z")));
      }

      annehmen.annehmen(MANDANT, bestaetigung, "test");

      await()
          .atMost(Duration.ofSeconds(5))
          .until(() ->
              jdbc.sql("select status from prozesse.vorgang where id = :id")
                  .param("id", vorgang)
                  .query(String.class)
                  .single()
                  .equals("ZUGEORDNET"));
      assertThat(
              jdbc.sql(
                      """
                      select count(*) from ereignisse.event_publication
                      where status = 'PROCESSING' and listener_id like '%EventExternalizer%'
                      """)
                  .query(Long.class)
                  .single())
          .isGreaterThanOrEqualTo(30);
    } finally {
      docker.unpauseContainerCmd(KAFKA.getContainerId()).exec();
    }
  }

  private int versuche(UUID vorgang) {
    return jdbc.sql(
            """
            select coalesce(max(completion_attempts), 0) from ereignisse.event_publication
            where serialized_event like :vorgang
            """)
        .param("vorgang", "%" + vorgang + "%")
        .query(Integer.class)
        .single();
  }

  private void veroeffentlichen(Object ereignis) {
    transaktion.executeWithoutResult(_ -> ereignisse.publishEvent(ereignis));
  }

  private static List<ConsumerRecord<String, String>> empfangen(String schluessel, int anzahl) {
    var gefunden = new ArrayList<ConsumerRecord<String, String>>();
    try (var verbraucher =
        new KafkaConsumer<String, String>(
            Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "mako-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest"),
            new StringDeserializer(),
            new StringDeserializer())) {
      verbraucher.subscribe(List.of(VorgangsereignisseNachKafka.THEMA));
      await()
          .atMost(Duration.ofSeconds(60))
          .until(() -> {
            for (var datensatz : verbraucher.poll(Duration.ofMillis(500))) {
              if (datensatz.key().equals(schluessel)) {
                gefunden.add(datensatz);
              }
            }
            return gefunden.size() >= anzahl;
          });
    }
    return gefunden;
  }
}
