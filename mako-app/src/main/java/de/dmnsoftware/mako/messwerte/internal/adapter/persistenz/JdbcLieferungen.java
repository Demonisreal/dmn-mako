package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.internal.application.Abdeckung;
import de.dmnsoftware.mako.messwerte.internal.application.Abschnitt;
import de.dmnsoftware.mako.messwerte.internal.application.Bestandslieferung;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungen;
import de.dmnsoftware.mako.messwerte.internal.application.NeueLieferung;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLieferungen implements Lieferungen {

  private final JdbcClient jdbc;

  JdbcLieferungen(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Long> anlegen(NeueLieferung lieferung) {
    var kopf = lieferung.kopf();
    return jdbc.sql(
            """
            insert into messwerte.lieferung
              (mandant_id, nachricht_id, interchange_id, pruefidentifikator, absender,
               dokumentennummer, meldepunkt, version, art, status, grund, inhalt_sha256, importiert_um)
            values
              (:mandant, :nachricht, :interchange, :pruefidentifikator, :absender,
               :dokumentennummer, :meldepunkt, :version, :art, :status, :grund, :sha256, :importiert)
            on conflict do nothing
            returning id
            """)
        .param("mandant", kopf.mandant())
        .param("nachricht", kopf.nachricht())
        .param("interchange", kopf.interchange())
        .param("pruefidentifikator", kopf.pruefidentifikator())
        .param("absender", kopf.absender())
        .param("dokumentennummer", kopf.dokumentennummer())
        .param("meldepunkt", lieferung.meldepunkt().orElse(null))
        .param("version", Timestamp.from(kopf.version()))
        .param("art", lieferung.art())
        .param("status", lieferung.status())
        .param("grund", lieferung.grund().map(Enum::name).orElse(null))
        .param("sha256", lieferung.inhaltSha256())
        .param("importiert", Timestamp.from(lieferung.importiertUm()))
        .query(Long.class)
        .optional();
  }

  @Override
  public Optional<Bestandslieferung> zumDokument(
      String mandant, String absender, String dokumentennummer) {
    return jdbc.sql(
            """
            select l.id, l.nachricht_id, l.art, l.status, l.inhalt_sha256,
                   array(select lz.zeitreihe_id from messwerte.lieferung_zeitreihe lz
                         where lz.lieferung_id = l.id order by lz.zeitreihe_id) as zeitreihen
            from messwerte.lieferung l
            where l.mandant_id = :mandant and l.absender = :absender
              and l.dokumentennummer = :dokumentennummer
              and l.status in ('IMPORTIERT', 'STORNIERT')
            """)
        .param("mandant", mandant)
        .param("absender", absender)
        .param("dokumentennummer", dokumentennummer)
        .query((zeile, nummer) ->
            new Bestandslieferung(
                zeile.getLong("id"),
                zeile.getObject("nachricht_id", UUID.class),
                zeile.getString("art"),
                zeile.getString("status"),
                zeile.getString("inhalt_sha256"),
                Arrays.asList((Long[]) zeile.getArray("zeitreihen").getArray())))
        .optional();
  }

  @Override
  public void zuordnen(List<Abschnitt> abschnitte) {
    if (abschnitte.isEmpty()) {
      return;
    }
    var batch =
        jdbc.sql(
                """
                insert into messwerte.lieferung_zeitreihe
                  (mandant_id, lieferung_id, zeitreihe_id, beginn, ende, anzahl)
                values (:mandant, :lieferung, :zeitreihe, :beginn, :ende, :anzahl)
                """)
            .batch();
    for (var abschnitt : abschnitte) {
      batch.entry(eintrag ->
          eintrag
              .param("mandant", abschnitt.mandant())
              .param("lieferung", abschnitt.lieferung())
              .param("zeitreihe", abschnitt.zeitreihe())
              .param("beginn", Timestamp.from(abschnitt.zeitraum().beginn()))
              .param("ende", Timestamp.from(abschnitt.zeitraum().ende()))
              .param("anzahl", abschnitt.anzahl()));
    }
    batch.update();
  }

  @Override
  public List<Abschnitt> ueberschneidend(long zeitreihe, Zeitraum zeitraum) {
    return jdbc.sql(
            """
            select lz.mandant_id, lz.lieferung_id, lz.zeitreihe_id, lz.beginn, lz.ende, lz.anzahl
            from messwerte.lieferung_zeitreihe lz
            join messwerte.lieferung l on l.id = lz.lieferung_id
            where lz.zeitreihe_id = :zeitreihe and lz.ende > :beginn and lz.beginn < :ende
              and l.status = 'IMPORTIERT'
            """)
        .param("zeitreihe", zeitreihe)
        .param("beginn", Timestamp.from(zeitraum.beginn()))
        .param("ende", Timestamp.from(zeitraum.ende()))
        .query((zeile, nummer) ->
            new Abschnitt(
                zeile.getString("mandant_id"),
                zeile.getLong("lieferung_id"),
                zeile.getLong("zeitreihe_id"),
                new Zeitraum(
                    zeile.getTimestamp("beginn").toInstant(),
                    zeile.getTimestamp("ende").toInstant()),
                zeile.getInt("anzahl")))
        .list();
  }

  @Override
  public void stornieren(long lieferung, long storno) {
    jdbc.sql(
            """
            update messwerte.lieferung
            set status = 'STORNIERT', storniert_durch = :storno
            where id = :lieferung and status = 'IMPORTIERT'
            """)
        .param("lieferung", lieferung)
        .param("storno", storno)
        .update();
  }

  @Override
  public List<Abdeckung> abdeckung(String mandant, Instant endeNach) {
    var abdeckung = new LinkedHashMap<Zeitreihe, List<Zeitraum>>();
    jdbc.sql(
            """
            select z.id, z.mandant_id, z.art, z.meldepunkt, z.obis, z.geraet, z.einheit,
                   lower(b.bereich) as beginn, upper(b.bereich) as ende
            from (
              select lz.zeitreihe_id,
                     unnest(range_agg(tstzrange(lz.beginn, lz.ende))) as bereich
              from messwerte.lieferung_zeitreihe lz
              join messwerte.lieferung l on l.id = lz.lieferung_id
              where lz.mandant_id = :mandant and lz.ende > :endeNach
                and l.status = 'IMPORTIERT' and l.art = 'LASTGANG'
              group by lz.zeitreihe_id
            ) b
            join messwerte.zeitreihe z on z.id = b.zeitreihe_id
            order by z.id, beginn
            """)
        .param("mandant", mandant)
        .param("endeNach", Timestamp.from(endeNach))
        .query(zeile -> {
          abdeckung
              .computeIfAbsent(JdbcZeitreihen.zeitreihe(zeile), zeitreihe -> new ArrayList<>())
              .add(
                  new Zeitraum(
                      zeile.getTimestamp("beginn").toInstant(),
                      zeile.getTimestamp("ende").toInstant()));
        });
    return abdeckung.entrySet().stream()
        .map(eintrag -> new Abdeckung(eintrag.getKey(), eintrag.getValue()))
        .toList();
  }
}
