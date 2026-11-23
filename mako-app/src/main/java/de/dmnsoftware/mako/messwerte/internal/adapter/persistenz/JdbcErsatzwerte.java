package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.internal.application.Ersatzwerte;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcErsatzwerte implements Ersatzwerte {

  private final JdbcClient jdbc;

  JdbcErsatzwerte(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public int anlegen(Zeitreihe zeitreihe, long befund, List<Ersatzwert> werte, Instant jetzt) {
    if (werte.isEmpty()) {
      return 0;
    }
    return jdbc.sql(
            """
            insert into messwerte.ersatzwert
              (mandant_id, zeitreihe_id, beginn, wert, verfahren, befund_id, gebildet_um)
            select :mandant, :zeitreihe, w.beginn, w.wert, w.verfahren, :befund, :jetzt
            from unnest(cast(:beginne as timestamptz[]), cast(:werte as numeric[]), :verfahren)
              as w(beginn, wert, verfahren)
            on conflict (zeitreihe_id, beginn) do nothing
            returning beginn
            """)
        .param("mandant", zeitreihe.schluessel().mandant())
        .param("zeitreihe", zeitreihe.id())
        .param("befund", befund)
        .param("jetzt", Timestamp.from(jetzt))
        .param(
            "beginne", werte.stream().map(wert -> wert.beginn().toString()).toArray(String[]::new))
        .param(
            "werte", werte.stream().map(wert -> wert.wert().toPlainString()).toArray(String[]::new))
        .param(
            "verfahren", werte.stream().map(wert -> wert.verfahren().name()).toArray(String[]::new))
        .query(Timestamp.class)
        .list()
        .size();
  }
}
