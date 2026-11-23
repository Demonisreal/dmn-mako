package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Neuerposten;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import de.dmnsoftware.mako.messwerte.internal.application.Postenausgang;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcImportposten implements Importposten {

  private final JdbcClient jdbc;

  JdbcImportposten(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean anlegen(Neuerposten posten) {
    return jdbc.sql(
                """
                insert into messwerte.importposten
                  (mandant_id, nachricht_id, interchange_id, pruefidentifikator, status, grund,
                   faellig_um, angelegt_um)
                values
                  (:mandant, :nachricht, :interchange, :pruefidentifikator, :status, :grund,
                   :angelegt, :angelegt)
                on conflict (nachricht_id) do nothing
                """)
            .param("mandant", posten.mandant())
            .param("nachricht", posten.nachricht())
            .param("interchange", posten.interchange())
            .param("pruefidentifikator", posten.pruefidentifikator())
            .param("status", posten.abgewiesen().isPresent() ? "ABGEWIESEN" : "OFFEN")
            .param("grund", posten.abgewiesen().map(Enum::name).orElse(null))
            .param("angelegt", Timestamp.from(posten.angelegtUm()))
            .update()
        == 1;
  }

  @Override
  public List<Posten> beanspruchen(Instant jetzt, int hoechstens) {
    return jdbc.sql(
            """
            select id, mandant_id, nachricht_id, interchange_id, pruefidentifikator, versuche,
                   faellig_um, angelegt_um
            from messwerte.importposten
            where status = 'OFFEN' and faellig_um <= :jetzt
            order by faellig_um, id
            limit :hoechstens
            for update skip locked
            """)
        .param("jetzt", Timestamp.from(jetzt))
        .param("hoechstens", hoechstens)
        .query((zeile, nummer) ->
            new Posten(
                zeile.getLong("id"),
                zeile.getString("mandant_id"),
                zeile.getObject("nachricht_id", UUID.class),
                zeile.getObject("interchange_id", UUID.class),
                zeile.getString("pruefidentifikator"),
                zeile.getInt("versuche"),
                zeile.getTimestamp("faellig_um").toInstant(),
                zeile.getTimestamp("angelegt_um").toInstant()))
        .list();
  }

  @Override
  public boolean faellig(Instant jetzt) {
    return jdbc.sql(
            """
            select exists (
              select 1 from messwerte.importposten where status = 'OFFEN' and faellig_um <= :jetzt)
            """)
        .param("jetzt", Timestamp.from(jetzt))
        .query(Boolean.class)
        .single();
  }

  @Override
  public void abschliessen(Posten posten, Postenausgang ausgang) {
    var aenderung =
        switch (ausgang) {
          case Postenausgang.Erledigt erledigt ->
              jdbc.sql(
                      """
                      update messwerte.importposten
                      set status = 'ERLEDIGT', lieferung_id = :lieferung, grund = null
                      where id = :id and status = 'OFFEN'
                      """)
                  .param("lieferung", erledigt.lieferung());
          case Postenausgang.Dublette dublette ->
              jdbc.sql(
                      """
                      update messwerte.importposten
                      set status = 'DUBLETTE', lieferung_id = :lieferung, grund = null
                      where id = :id and status = 'OFFEN'
                      """)
                  .param("lieferung", dublette.lieferung());
          case Postenausgang.Abgewiesen abgewiesen ->
              jdbc.sql(
                      """
                      update messwerte.importposten
                      set status = 'ABGEWIESEN', grund = :grund, lieferung_id = :lieferung
                      where id = :id and status = 'OFFEN'
                      """)
                  .param("grund", abgewiesen.grund().name())
                  .param("lieferung", abgewiesen.lieferung().orElse(null));
          case Postenausgang.Zurueckgestellt zurueckgestellt ->
              jdbc.sql(
                      """
                      update messwerte.importposten
                      set faellig_um = :faellig
                      where id = :id and status = 'OFFEN'
                      """)
                  .param("faellig", Timestamp.from(zurueckgestellt.faelligUm()));
          case Postenausgang.Gescheitert gescheitert ->
              jdbc.sql(
                      """
                      update messwerte.importposten
                      set versuche = versuche + 1, grund = :grund, faellig_um = :faellig
                      where id = :id and status = 'OFFEN'
                      """)
                  .param("grund", gescheitert.grund())
                  .param("faellig", Timestamp.from(gescheitert.faelligUm()));
          case Postenausgang.Fehlgeschlagen _ ->
              jdbc.sql(
                  """
                  update messwerte.importposten
                  set versuche = versuche + 1, status = 'FEHLGESCHLAGEN', grund = 'TECHNISCH'
                  where id = :id and status = 'OFFEN'
                  """);
        };
    aenderung.param("id", posten.id()).update();
  }

  @Override
  public boolean erneutOeffnen(String mandant, UUID nachricht, Instant jetzt) {
    return jdbc.sql(
                """
                update messwerte.importposten
                set status = 'OFFEN', versuche = 0, faellig_um = :jetzt, grund = null,
                    lieferung_id = null
                where mandant_id = :mandant and nachricht_id = :nachricht
                  and status in ('ABGEWIESEN', 'FEHLGESCHLAGEN')
                """)
            .param("jetzt", Timestamp.from(jetzt))
            .param("mandant", mandant)
            .param("nachricht", nachricht)
            .update()
        == 1;
  }

  @Override
  public int offen() {
    return anzahl("OFFEN");
  }

  @Override
  public int fehlgeschlagen() {
    return anzahl("FEHLGESCHLAGEN");
  }

  private int anzahl(String status) {
    return jdbc.sql("select count(*) from messwerte.importposten where status = :status")
        .param("status", status)
        .query(Integer.class)
        .single();
  }
}
