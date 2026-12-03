package de.dmnsoftware.mako.klaerfall.internal.adapter.persistenz;

import de.dmnsoftware.mako.klaerfall.internal.application.Klaerfaelle;
import de.dmnsoftware.mako.klaerfall.internal.domain.Bezugsart;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfall;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcKlaerfaelle implements Klaerfaelle {

  private final JdbcClient jdbc;

  JdbcKlaerfaelle(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean anlegen(Klaerfall klaerfall) {
    var angelegt =
        jdbc.sql(
                    """
                    insert into klaerfall.klaerfall
                      (id, mandant_id, ursache, prioritaet, bezug_art, bezug_id, code, frist_um,
                       quelle_ereignis, angelegt_um)
                    values (:id, :mandant, :ursache, :prioritaet, :bezugArt, :bezug, :code,
                            :fristUm, :quelle, :angelegtUm)
                    on conflict (quelle_ereignis) do nothing
                    """)
                .param("id", klaerfall.id())
                .param("mandant", klaerfall.mandant())
                .param("ursache", klaerfall.ursache().name())
                .param("prioritaet", klaerfall.prioritaet().name())
                .param("bezugArt", klaerfall.bezugsart().name())
                .param("bezug", klaerfall.bezug())
                .param("code", klaerfall.code().orElse(null))
                .param("fristUm", Timestamp.from(klaerfall.fristUm()))
                .param("quelle", klaerfall.quelleEreignis())
                .param("angelegtUm", Timestamp.from(klaerfall.angelegtUm()))
                .update()
            == 1;
    if (angelegt) {
      jdbc.sql(
              """
              insert into klaerfall.klaerfall_eintrag
                (mandant_id, klaerfall_id, nummer, art, status_neu, von, zeitpunkt)
              values (:mandant, :klaerfall, 1, 'ANGELEGT', 'OFFEN', 'system', :zeitpunkt)
              """)
          .param("mandant", klaerfall.mandant())
          .param("klaerfall", klaerfall.id())
          .param("zeitpunkt", Timestamp.from(klaerfall.angelegtUm()))
          .update();
    }
    return angelegt;
  }

  @Override
  public List<UUID> offeneZu(String mandant, Bezugsart art, UUID bezug) {
    return jdbc.sql(
            """
            select id from klaerfall.klaerfall_stand
            where mandant_id = :mandant and bezug_art = :art and bezug_id = :bezug
              and status = 'OFFEN'
            order by angelegt_um, id
            """)
        .param("mandant", mandant)
        .param("art", art.name())
        .param("bezug", bezug)
        .query(UUID.class)
        .list();
  }

  @Override
  public void hinweisAnhaengen(
      String mandant, UUID klaerfall, String begruendung, UUID quelleEreignis, Instant zeitpunkt) {
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(cast(:klaerfall as text), 0))")
        .param("klaerfall", klaerfall)
        .query()
        .singleRow();
    jdbc.sql(
            """
            insert into klaerfall.klaerfall_eintrag
              (mandant_id, klaerfall_id, nummer, art, begruendung, von, zeitpunkt, quelle_ereignis)
            select :mandant, :klaerfall, coalesce(max(nummer), 0) + 1, 'HINWEIS', :begruendung,
                   'system', :zeitpunkt, :quelle
            from klaerfall.klaerfall_eintrag
            where klaerfall_id = :klaerfall
            on conflict (klaerfall_id, quelle_ereignis) do nothing
            """)
        .param("mandant", mandant)
        .param("klaerfall", klaerfall)
        .param("begruendung", begruendung)
        .param("zeitpunkt", Timestamp.from(zeitpunkt))
        .param("quelle", quelleEreignis)
        .update();
  }
}
