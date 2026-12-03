package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.mako.MakoIT;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@MakoIT
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(
    properties = {
      "mako.ereignisse.neuzustellung.takt=1h",
      "mako.ereignisse.neuzustellung.alter=0s",
      "mako.ereignisse.neuzustellung.grundabstand=0s",
      "mako.ereignisse.neuzustellung.hoechstversuche=3"
    })
class NeuzustellungIT {

  record Stoerung(UUID kennung) {}

  static final AtomicInteger AUFRUFE = new AtomicInteger();

  private final Neuzustellung neuzustellung;
  private final ApplicationEventPublisher ereignisse;
  private final TransactionTemplate transaktion;
  private final JdbcClient jdbc;
  private final MeterRegistry messwerte;

  @Autowired
  NeuzustellungIT(
      Neuzustellung neuzustellung,
      ApplicationEventPublisher ereignisse,
      TransactionTemplate transaktion,
      JdbcClient jdbc,
      MeterRegistry messwerte) {
    this.neuzustellung = neuzustellung;
    this.ereignisse = ereignisse;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
    this.messwerte = messwerte;
  }

  @Test
  void scheiterndeZustellungWirdWiederholtUndNachDerHoechstzahlAufgegeben(CapturedOutput ausgabe) {
    var kennung = UUID.randomUUID();
    AUFRUFE.set(0);
    transaktion.executeWithoutResult(status -> ereignisse.publishEvent(new Stoerung(kennung)));
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> AUFRUFE.get() == 1 && "FAILED".equals(status(kennung)));

    neuzustellung.zustellen();
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> AUFRUFE.get() == 2 && "FAILED".equals(status(kennung)));

    neuzustellung.zustellen();
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> AUFRUFE.get() == 3 && status(kennung).isEmpty());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(
                  jdbc.sql(
                          """
                          select listener, ereignistyp, ereignis, versuche
                          from ereignisse.aufgegeben
                          """)
                      .query()
                      .listOfRows())
              .singleElement()
              .satisfies(zeile -> {
                assertThat((String) zeile.get("listener")).contains("Stoerempfaenger.empfangen");
                assertThat((String) zeile.get("ereignistyp")).endsWith("Stoerung");
                assertThat((String) zeile.get("ereignis")).contains(kennung.toString());
                assertThat(zeile.get("versuche")).isEqualTo(3);
              });
          assertThat(messwerte.find("mako.ereignisse.aufgegeben").counters())
              .singleElement()
              .satisfies(zaehler -> {
                assertThat(zaehler.getId().getTag("listener"))
                    .isEqualTo("Stoerempfaenger.empfangen");
                assertThat(zaehler.count()).isEqualTo(1);
              });
          assertThat(ausgabe)
              .contains("nach 3 Zustellversuchen aufgegeben")
              .doesNotContain(kennung.toString());
        });
    neuzustellung.zustellen();
    await().during(Duration.ofSeconds(1)).until(() -> AUFRUFE.get() == 3);
  }

  private String status(UUID kennung) {
    return jdbc.sql(
            """
            select status from ereignisse.event_publication
            where serialized_event like :kennung
            """)
        .param("kennung", "%" + kennung + "%")
        .query(String.class)
        .optional()
        .orElse("");
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Stoerer {

    @Bean
    Stoerempfaenger stoerempfaenger() {
      return new Stoerempfaenger();
    }
  }

  static class Stoerempfaenger {

    @ApplicationModuleListener
    void empfangen(Stoerung stoerung) {
      AUFRUFE.incrementAndGet();
      throw new IllegalStateException("Absichtlich gescheitert");
    }
  }
}
