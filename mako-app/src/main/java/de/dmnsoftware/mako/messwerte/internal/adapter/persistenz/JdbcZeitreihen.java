package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.internal.application.NeueZeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcZeitreihen implements Zeitreihen {

  private static final Comparator<Zeitreihenschluessel> NATUERLICH =
      Comparator.comparing(Zeitreihenschluessel::mandant)
          .thenComparing(schluessel -> schluessel.art().name())
          .thenComparing(Zeitreihenschluessel::meldepunkt)
          .thenComparing(Zeitreihenschluessel::obis)
          .thenComparing(Zeitreihenschluessel::geraet);

  private final JdbcClient jdbc;

  JdbcZeitreihen(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Zeitreihe> anlegen(List<NeueZeitreihe> neue, Instant jetzt) {
    if (neue.isEmpty()) {
      return List.of();
    }
    var ersteEinheit = new LinkedHashMap<Zeitreihenschluessel, String>();
    neue.forEach(
        zeitreihe -> ersteEinheit.putIfAbsent(zeitreihe.schluessel(), zeitreihe.einheit()));
    var schluessel = ersteEinheit.keySet().stream().sorted(NATUERLICH).toList();
    jdbc.sql(
            """
            insert into messwerte.zeitreihe
              (mandant_id, art, meldepunkt, obis, geraet, einheit, angelegt_um)
            select k.mandant, k.art, k.meldepunkt, k.obis, k.geraet, k.einheit, :jetzt
            from unnest(:mandanten, :arten, :meldepunkte, :obis, :geraete, :einheiten)
              with ordinality as k(mandant, art, meldepunkt, obis, geraet, einheit, nr)
            order by k.nr
            on conflict do nothing
            """)
        .param("mandanten", spalte(schluessel, Zeitreihenschluessel::mandant))
        .param("arten", spalte(schluessel, eintrag -> eintrag.art().name()))
        .param("meldepunkte", spalte(schluessel, Zeitreihenschluessel::meldepunkt))
        .param("obis", spalte(schluessel, Zeitreihenschluessel::obis))
        .param("geraete", spalte(schluessel, Zeitreihenschluessel::geraet))
        .param("einheiten", schluessel.stream().map(ersteEinheit::get).toArray(String[]::new))
        .param("jetzt", Timestamp.from(jetzt))
        .update();
    return jdbc.sql(
            """
            select z.id, z.mandant_id, z.art, z.meldepunkt, z.obis, z.geraet, z.einheit
            from messwerte.zeitreihe z
            join unnest(:mandanten, :arten, :meldepunkte, :obis, :geraete)
              as k(mandant, art, meldepunkt, obis, geraet)
              on z.mandant_id = k.mandant and z.art = k.art and z.meldepunkt = k.meldepunkt
                 and z.obis = k.obis and z.geraet = k.geraet
            order by z.id
            """)
        .param("mandanten", spalte(schluessel, Zeitreihenschluessel::mandant))
        .param("arten", spalte(schluessel, eintrag -> eintrag.art().name()))
        .param("meldepunkte", spalte(schluessel, Zeitreihenschluessel::meldepunkt))
        .param("obis", spalte(schluessel, Zeitreihenschluessel::obis))
        .param("geraete", spalte(schluessel, Zeitreihenschluessel::geraet))
        .query((zeile, nummer) -> zeitreihe(zeile))
        .list();
  }

  @Override
  public List<Zeitreihe> sperren(Collection<Long> zeitreihen) {
    if (zeitreihen.isEmpty()) {
      return List.of();
    }
    jdbc.sql("set local lock_timeout = '10s'").update();
    return jdbc.sql(
            """
            select id, mandant_id, art, meldepunkt, obis, geraet, einheit
            from messwerte.zeitreihe
            where id = any(:ids)
            order by id
            for update
            """)
        .param("ids", zeitreihen.toArray(Long[]::new))
        .query((zeile, nummer) -> zeitreihe(zeile))
        .list();
  }

  @Override
  public List<String> mandanten() {
    return jdbc.sql("select distinct mandant_id from messwerte.zeitreihe order by mandant_id")
        .query(String.class)
        .list();
  }

  static Zeitreihe zeitreihe(ResultSet zeile) throws SQLException {
    return new Zeitreihe(
        zeile.getLong("id"),
        new Zeitreihenschluessel(
            zeile.getString("mandant_id"),
            Messwertart.valueOf(zeile.getString("art")),
            zeile.getString("meldepunkt"),
            zeile.getString("obis"),
            zeile.getString("geraet")),
        zeile.getString("einheit"));
  }

  private static String[] spalte(
      List<Zeitreihenschluessel> schluessel, Function<Zeitreihenschluessel, String> wert) {
    return schluessel.stream().map(wert).toArray(String[]::new);
  }
}
