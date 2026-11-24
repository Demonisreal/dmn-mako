package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.MakoIT;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@MakoIT
class OffeneEreignisseIT {

  private final JdbcClient jdbc;
  private final MeterRegistry messwerte;

  @Autowired
  OffeneEreignisseIT(JdbcClient jdbc, MeterRegistry messwerte) {
    this.jdbc = jdbc;
    this.messwerte = messwerte;
  }

  @Test
  void zaehltNurOffenePublikationenAelterAlsFuenfMinuten() {
    var jetzt = Instant.now();
    publikation(jetzt.minus(Duration.ofMinutes(6)), null);
    publikation(jetzt.minus(Duration.ofMinutes(30)), null);
    publikation(jetzt.minus(Duration.ofMinutes(4)), null);
    publikation(jetzt.minus(Duration.ofMinutes(10)), jetzt.minus(Duration.ofMinutes(9)));

    assertThat(messwerte.get("mako.ereignisse.offen").gauge().value()).isEqualTo(2);
  }

  private void publikation(Instant veroeffentlicht, Instant erledigt) {
    jdbc.sql(
            """
            insert into ereignisse.event_publication
              (id, listener_id, event_type, serialized_event, publication_date, completion_date,
               status, completion_attempts)
            values (:id, 'test', 'Test', '{}', :veroeffentlicht, :erledigt, :status, 1)
            """)
        .param("id", UUID.randomUUID())
        .param("veroeffentlicht", Timestamp.from(veroeffentlicht))
        .param("erledigt", erledigt == null ? null : Timestamp.from(erledigt))
        .param("status", erledigt == null ? "PUBLISHED" : "COMPLETED")
        .update();
  }
}
