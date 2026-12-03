package de.dmnsoftware.mako.prozesse.internal.adapter.zeitplan;

import de.dmnsoftware.mako.prozesse.internal.application.Fristensuche;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcFristensuche implements Fristensuche {

  private final JdbcClient jdbc;

  JdbcFristensuche(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Treffer> faellig(Instant jetzt, int hoechstens) {
    return jdbc.sql(
            """
            select id, mandant_id, fehlversuche from prozesse.frist
            where status in ('OFFEN', 'ERINNERT') and faellig_um < :jetzt
              and (fehlversuche = 0 or naechster_versuch_um <= :jetzt)
            order by faellig_um
            limit :hoechstens
            """)
        .param("jetzt", Timestamp.from(jetzt))
        .param("hoechstens", hoechstens)
        .query(JdbcFristensuche::treffer)
        .list();
  }

  @Override
  public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
    return jdbc.sql(
            """
            select id, mandant_id, fehlversuche from prozesse.frist
            where status = 'OFFEN' and erinnern_um < :jetzt and faellig_um >= :jetzt
              and (fehlversuche = 0 or naechster_versuch_um <= :jetzt)
            order by erinnern_um
            limit :hoechstens
            """)
        .param("jetzt", Timestamp.from(jetzt))
        .param("hoechstens", hoechstens)
        .query(JdbcFristensuche::treffer)
        .list();
  }

  private static Treffer treffer(ResultSet zeile, int nummer) throws SQLException {
    return new Treffer(
        zeile.getObject("id", UUID.class),
        zeile.getString("mandant_id"),
        zeile.getInt("fehlversuche"));
  }
}
