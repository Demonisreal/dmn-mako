package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.application.Befunde;
import de.dmnsoftware.mako.messwerte.internal.application.NeuerBefund;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.OffenerBefund;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcBefunde implements Befunde {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcBefunde(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public Optional<Long> eroeffnen(NeuerBefund neu) {
    var befund = neu.befund();
    var details = new TreeMap<String, Object>(befund.details());
    details.put("lieferungen", befund.lieferungen());
    return jdbc.sql(
            """
            insert into messwerte.befund
              (mandant_id, zeitreihe_id, lieferung_id, regel, beginn, ende, anzahl, details, status,
               erkannt_um)
            values
              (:mandant, :zeitreihe, :lieferung, :regel, :beginn, :ende, :anzahl,
               cast(:details as jsonb), 'OFFEN', :erkannt)
            on conflict (zeitreihe_id, regel, beginn) where status = 'OFFEN' do nothing
            returning id
            """)
        .param("mandant", neu.zeitreihe().schluessel().mandant())
        .param("zeitreihe", neu.zeitreihe().id())
        .param("lieferung", neu.lieferung().orElse(null))
        .param("regel", befund.regel().name())
        .param("beginn", Timestamp.from(befund.beginn()))
        .param("ende", Timestamp.from(befund.ende()))
        .param("anzahl", befund.anzahl())
        .param("details", json.writeValueAsString(details))
        .param("erkannt", Timestamp.from(neu.erkanntUm()))
        .query(Long.class)
        .optional();
  }

  @Override
  public List<OffenerBefund> offen(long zeitreihe, Set<Plausibilitaetsregel> regeln) {
    return jdbc.sql(
            """
            select id, regel, beginn, ende, anzahl,
                   array(select jsonb_array_elements_text(details -> 'lieferungen')::bigint)
                     as lieferungen
            from messwerte.befund
            where zeitreihe_id = :zeitreihe and status = 'OFFEN' and regel = any(:regeln)
            order by beginn, id
            """)
        .param("zeitreihe", zeitreihe)
        .param("regeln", regeln.stream().map(Enum::name).toArray(String[]::new))
        .query((zeile, nummer) ->
            new OffenerBefund(
                zeile.getLong("id"),
                Plausibilitaetsregel.valueOf(zeile.getString("regel")),
                zeile.getTimestamp("beginn").toInstant(),
                zeile.getTimestamp("ende").toInstant(),
                zeile.getInt("anzahl"),
                Arrays.asList((Long[]) zeile.getArray("lieferungen").getArray())))
        .list();
  }

  @Override
  public void schliessen(Collection<Long> befunde, Instant jetzt) {
    jdbc.sql(
            """
            update messwerte.befund
            set status = 'GESCHLOSSEN', geschlossen_um = :jetzt
            where id = any(:befunde) and status = 'OFFEN'
            """)
        .param("befunde", befunde.toArray(Long[]::new))
        .param("jetzt", Timestamp.from(jetzt))
        .update();
  }
}
