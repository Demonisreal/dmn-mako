package de.dmnsoftware.mako.edifact.internal.adapter;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.edifact.internal.domain.Eingangsleser;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcNachrichten implements Nachrichten {

  private final JdbcClient jdbc;

  JdbcNachrichten(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Nachrichtenrohling rohling(String mandant, UUID nachricht) {
    return jdbc.sql(
            """
            select i.kopfdaten, i.referenz, n.rohdaten
            from edifact.nachricht n
            join edifact.interchange i on i.id = n.interchange_id
            where n.id = :nachricht and n.mandant_id = :mandant
            """)
        .param("nachricht", nachricht)
        .param("mandant", mandant)
        .query((zeile, nummer) ->
            Eingangsleser.rohling(
                zeile.getBytes("kopfdaten"),
                zeile.getString("referenz"),
                zeile.getBytes("rohdaten")))
        .single();
  }
}
