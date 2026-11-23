package de.dmnsoftware.mako.plattform;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

class JdbcAufgegebeneEreignisse implements AufgegebeneEreignisse {

  private final JdbcClient jdbc;
  private final Clock uhr;

  JdbcAufgegebeneEreignisse(JdbcClient jdbc, Clock uhr) {
    this.jdbc = jdbc;
    this.uhr = uhr;
  }

  @Override
  public void sichern(UUID publikation, int versuche) {
    jdbc.sql(
            """
            insert into ereignisse.aufgegeben
              (id, listener, ereignistyp, ereignis, versuche, aufgegeben_um)
            select id, listener_id, event_type, serialized_event, :versuche, :jetzt
            from ereignisse.event_publication
            where id = :publikation
            on conflict (id) do nothing
            """)
        .param("versuche", versuche)
        .param("jetzt", Timestamp.from(uhr.instant()))
        .param("publikation", publikation)
        .update();
  }
}
