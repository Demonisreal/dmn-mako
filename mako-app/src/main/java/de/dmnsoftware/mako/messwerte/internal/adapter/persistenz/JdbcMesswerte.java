package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.mako.messwerte.internal.application.Bestandsmenge;
import de.dmnsoftware.mako.messwerte.internal.application.Messwerte;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Vorwert;
import de.dmnsoftware.mako.messwerte.internal.domain.version.Wertversion;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMesswerte implements Messwerte {

  private final JdbcClient jdbc;

  JdbcMesswerte(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void anhaengen(
      Zeitreihe zeitreihe, long lieferung, Instant version, List<Viertelstundenwert> werte) {
    var batch =
        jdbc.sql(
                """
                insert into messwerte.messwert
                  (zeitreihe_id, beginn, version, lieferung_id, status, wert, mandant_id)
                values (:zeitreihe, :beginn, :version, :lieferung, :status, :wert, :mandant)
                """)
            .batch();
    var stand = Timestamp.from(version);
    for (var wert : werte) {
      batch.entry(eintrag ->
          eintrag
              .param("zeitreihe", zeitreihe.id())
              .param("beginn", Timestamp.from(wert.beginn()))
              .param("version", stand)
              .param("lieferung", lieferung)
              .param("status", wert.status().code())
              .param("wert", wert.wert())
              .param("mandant", zeitreihe.schluessel().mandant()));
    }
    batch.update();
  }

  @Override
  public List<Wertversion> versionen(long zeitreihe, Zeitraum zeitraum) {
    return jdbc.sql(
            """
            select m.beginn, m.version, m.status, m.wert, m.lieferung_id, l.nachricht_id
            from messwerte.messwert m
            join messwerte.lieferung l on l.id = m.lieferung_id
            where m.zeitreihe_id = :zeitreihe and m.beginn >= :beginn and m.beginn < :ende
            """)
        .param("zeitreihe", zeitreihe)
        .param("beginn", Timestamp.from(zeitraum.beginn()))
        .param("ende", Timestamp.from(zeitraum.ende()))
        .query((zeile, nummer) ->
            new Wertversion(
                zeile.getTimestamp("beginn").toInstant(),
                zeile.getTimestamp("version").toInstant(),
                Messwertstatus.ausCode(zeile.getShort("status")),
                zeile.getBigDecimal("wert"),
                zeile.getLong("lieferung_id"),
                zeile.getObject("nachricht_id", UUID.class)))
        .list();
  }

  @Override
  public List<Viertelstundenwert> aktuelle(long zeitreihe, Zeitraum zeitraum) {
    return jdbc.sql(
            """
            select distinct on (beginn) beginn, status, wert
            from messwerte.messwert
            where zeitreihe_id = :zeitreihe and beginn >= :beginn and beginn < :ende
            order by beginn, version desc
            """)
        .param("zeitreihe", zeitreihe)
        .param("beginn", Timestamp.from(zeitraum.beginn()))
        .param("ende", Timestamp.from(zeitraum.ende()))
        .query((zeile, nummer) ->
            new Viertelstundenwert(
                zeile.getTimestamp("beginn").toInstant(),
                Messwertstatus.ausCode(zeile.getShort("status")),
                zeile.getBigDecimal("wert"),
                List.of()))
        .list();
  }

  @Override
  public boolean zaehlerstandAnlegen(Zeitreihe zeitreihe, long lieferung, Zaehlerstand stand) {
    var ablesedatum =
        stand
            .ablesung()
            .flatMap(ablesung ->
                ablesung instanceof Mscons.Ablesedatum(var datum)
                    ? Optional.of(datum)
                    : Optional.empty());
    var ablesezeitpunkt =
        stand
            .ablesung()
            .flatMap(ablesung ->
                ablesung instanceof Mscons.Ablesezeitpunkt(var zeitpunkt)
                    ? Optional.of(Timestamp.from(zeitpunkt))
                    : Optional.empty());
    return jdbc.sql(
            """
            insert into messwerte.zaehlerstand
              (mandant_id, zeitreihe_id, zeitpunkt, lieferung_id, status, wert, ablesedatum,
               ablesezeitpunkt, aenderungszeitpunkt)
            values
              (:mandant, :zeitreihe, :zeitpunkt, :lieferung, :status, :wert, :ablesedatum,
               :ablesezeitpunkt, :aenderung)
            on conflict do nothing
            returning lieferung_id
            """)
        .param("mandant", zeitreihe.schluessel().mandant())
        .param("zeitreihe", zeitreihe.id())
        .param("zeitpunkt", Timestamp.from(stand.zeitpunkt()))
        .param("lieferung", lieferung)
        .param("status", stand.status().code())
        .param("wert", stand.wert())
        .param("ablesedatum", ablesedatum.orElse(null))
        .param("ablesezeitpunkt", ablesezeitpunkt.orElse(null))
        .param("aenderung", stand.aenderungszeitpunkt().map(Timestamp::from).orElse(null))
        .query(Long.class)
        .optional()
        .isPresent();
  }

  @Override
  public Optional<Vorwert> gueltigerStand(long zeitreihe, Instant zeitpunkt) {
    return jdbc.sql(
            """
            select lieferung_id, zeitpunkt, status, wert, ablesedatum, ablesezeitpunkt,
                   aenderungszeitpunkt
            from messwerte.zaehlerstand
            where zeitreihe_id = :zeitreihe and zeitpunkt = :zeitpunkt and not storniert
            """)
        .param("zeitreihe", zeitreihe)
        .param("zeitpunkt", Timestamp.from(zeitpunkt))
        .query((zeile, nummer) -> vorwert(zeile))
        .optional();
  }

  @Override
  public List<Vorwert> vorwerte(long zeitreihe, Instant vor, int anzahl) {
    return jdbc.sql(
            """
            select lieferung_id, zeitpunkt, status, wert, ablesedatum, ablesezeitpunkt,
                   aenderungszeitpunkt
            from messwerte.zaehlerstand
            where zeitreihe_id = :zeitreihe and zeitpunkt < :vor and not storniert
            order by zeitpunkt desc
            limit :anzahl
            """)
        .param("zeitreihe", zeitreihe)
        .param("vor", Timestamp.from(vor))
        .param("anzahl", anzahl)
        .query((zeile, nummer) -> vorwert(zeile))
        .list();
  }

  @Override
  public boolean energiemengeAnlegen(Zeitreihe zeitreihe, long lieferung, Energiemenge menge) {
    return jdbc.sql(
            """
            insert into messwerte.energiemenge
              (mandant_id, zeitreihe_id, beginn, ende, lieferung_id, status, wert)
            values (:mandant, :zeitreihe, :beginn, :ende, :lieferung, :status, :wert)
            on conflict do nothing
            returning lieferung_id
            """)
        .param("mandant", zeitreihe.schluessel().mandant())
        .param("zeitreihe", zeitreihe.id())
        .param("beginn", Timestamp.from(menge.beginn()))
        .param("ende", Timestamp.from(menge.ende()))
        .param("lieferung", lieferung)
        .param("status", menge.status().code())
        .param("wert", menge.wert())
        .query(Long.class)
        .optional()
        .isPresent();
  }

  @Override
  public Optional<Bestandsmenge> gueltigeMenge(long zeitreihe, Zeitraum zeitraum) {
    return jdbc.sql(
            """
            select lieferung_id, beginn, ende, status, wert
            from messwerte.energiemenge
            where zeitreihe_id = :zeitreihe and beginn = :beginn and ende = :ende and not storniert
            """)
        .param("zeitreihe", zeitreihe)
        .param("beginn", Timestamp.from(zeitraum.beginn()))
        .param("ende", Timestamp.from(zeitraum.ende()))
        .query((zeile, nummer) ->
            new Bestandsmenge(
                zeile.getLong("lieferung_id"),
                new Energiemenge(
                    zeile.getTimestamp("beginn").toInstant(),
                    zeile.getTimestamp("ende").toInstant(),
                    Messwertstatus.ausCode(zeile.getShort("status")),
                    zeile.getBigDecimal("wert"),
                    List.of())))
        .optional();
  }

  @Override
  public void zusatzangabenAnlegen(
      Zeitreihe zeitreihe, long lieferung, List<Zusatzangabe> angaben) {
    if (angaben.isEmpty()) {
      return;
    }
    var batch =
        jdbc.sql(
                """
                insert into messwerte.zusatzangabe
                  (mandant_id, lieferung_id, zeitreihe_id, beginn, kategorie, code)
                values (:mandant, :lieferung, :zeitreihe, :beginn, :kategorie, :code)
                """)
            .batch();
    for (var angabe : angaben.stream().distinct().toList()) {
      batch.entry(eintrag ->
          eintrag
              .param("mandant", zeitreihe.schluessel().mandant())
              .param("lieferung", lieferung)
              .param("zeitreihe", zeitreihe.id())
              .param("beginn", Timestamp.from(angabe.beginn()))
              .param("kategorie", angabe.kategorie())
              .param("code", angabe.code()));
    }
    batch.update();
  }

  @Override
  public void stornieren(long lieferung) {
    jdbc.sql("update messwerte.zaehlerstand set storniert = true where lieferung_id = :lieferung")
        .param("lieferung", lieferung)
        .update();
    jdbc.sql("update messwerte.energiemenge set storniert = true where lieferung_id = :lieferung")
        .param("lieferung", lieferung)
        .update();
  }

  private static Vorwert vorwert(ResultSet zeile) throws SQLException {
    Optional<Mscons.Ablesung> ablesung = Optional.empty();
    var datum = zeile.getObject("ablesedatum", LocalDate.class);
    var zeitpunkt = zeile.getTimestamp("ablesezeitpunkt");
    if (datum != null) {
      ablesung = Optional.of(new Mscons.Ablesedatum(datum));
    } else if (zeitpunkt != null) {
      ablesung = Optional.of(new Mscons.Ablesezeitpunkt(zeitpunkt.toInstant()));
    }
    var aenderung = Optional.ofNullable(zeile.getTimestamp("aenderungszeitpunkt"));
    return new Vorwert(
        zeile.getLong("lieferung_id"),
        new Zaehlerstand(
            zeile.getTimestamp("zeitpunkt").toInstant(),
            Messwertstatus.ausCode(zeile.getShort("status")),
            zeile.getBigDecimal("wert"),
            ablesung,
            aenderung.map(Timestamp::toInstant),
            List.of()));
  }
}
