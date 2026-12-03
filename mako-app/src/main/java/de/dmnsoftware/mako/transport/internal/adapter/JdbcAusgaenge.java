package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import de.dmnsoftware.mako.transport.internal.application.Ausgaenge;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAusgaenge implements Ausgaenge {

  private final JdbcClient jdbc;

  JdbcAusgaenge(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean anlegen(DateiZumVersand datei, Instant erzeugtUm) {
    return jdbc.sql(
                """
                insert into transport.ausgang
                  (id, mandant_id, auftrag_id, dateiname, inhalt, status, erzeugt_um)
                values (:id, :mandant, :auftrag, :dateiname, :inhalt, 'BEREIT', :erzeugtUm)
                on conflict (auftrag_id) do nothing
                """)
            .param("id", UUID.randomUUID())
            .param("mandant", datei.mandant())
            .param("auftrag", datei.auftrag())
            .param("dateiname", datei.dateiname())
            .param("inhalt", datei.inhalt())
            .param("erzeugtUm", Timestamp.from(erzeugtUm))
            .update()
        == 1;
  }

  @Override
  public boolean bereit(UUID auftrag) {
    return jdbc.sql("select status = 'BEREIT' from transport.ausgang where auftrag_id = :auftrag")
        .param("auftrag", auftrag)
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  @Override
  public boolean alsVersendet(UUID auftrag, Instant versendetUm) {
    return jdbc.sql(
                """
                update transport.ausgang set status = 'VERSENDET', versendet_um = :versendetUm
                where auftrag_id = :auftrag and status = 'BEREIT'
                """)
            .param("auftrag", auftrag)
            .param("versendetUm", Timestamp.from(versendetUm))
            .update()
        == 1;
  }
}
