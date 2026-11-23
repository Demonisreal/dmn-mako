package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.internal.application.Laufsperre;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLaufsperre implements Laufsperre {

  private final JdbcClient jdbc;

  JdbcLaufsperre(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean lueckenlauf(String mandant) {
    return jdbc.sql(
            "select pg_try_advisory_xact_lock(hashtext('messwerte.lueckenlauf'), hashtext(:mandant))")
        .param("mandant", mandant)
        .query(Boolean.class)
        .single();
  }
}
