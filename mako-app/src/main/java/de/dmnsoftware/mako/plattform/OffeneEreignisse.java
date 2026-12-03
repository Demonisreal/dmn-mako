package de.dmnsoftware.mako.plattform;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;

class OffeneEreignisse implements MeterBinder {

  private static final Duration ALTER = Duration.ofMinutes(5);

  private final JdbcClient jdbc;
  private final Clock uhr;

  OffeneEreignisse(JdbcClient jdbc, Clock uhr) {
    this.jdbc = jdbc;
    this.uhr = uhr;
  }

  @Override
  public void bindTo(MeterRegistry messwerte) {
    Gauge.builder("mako.ereignisse.offen", this, OffeneEreignisse::zaehlen)
        .description("Offene Ereignispublikationen, älter als fünf Minuten")
        .register(messwerte);
  }

  long zaehlen() {
    return jdbc.sql(
            """
            select count(*) from ereignisse.event_publication
            where completion_date is null and publication_date < :grenze
            """)
        .param("grenze", Timestamp.from(uhr.instant().minus(ALTER)))
        .query(Long.class)
        .single();
  }
}
