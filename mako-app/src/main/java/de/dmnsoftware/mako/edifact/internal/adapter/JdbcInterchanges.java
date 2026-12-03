package de.dmnsoftware.mako.edifact.internal.adapter;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.internal.application.Ausgehend;
import de.dmnsoftware.mako.edifact.internal.application.Interchanges;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.edifact.internal.domain.Nachrichtenausschnitt;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcInterchanges implements Interchanges {

  private final JdbcClient jdbc;

  JdbcInterchanges(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Anlage gelesenAnlegen(
      UUID id,
      String mandant,
      UUID eingang,
      Interchangekopf kopf,
      byte[] kopfdaten,
      Instant erfasstUm) {
    if (eingangAnlegen(
        id,
        mandant,
        eingang,
        Optional.of(kopf),
        kopfdaten,
        Interchangestatus.GELESEN,
        "",
        erfasstUm)) {
      return Anlage.NEU;
    }
    return eingangAnlegen(
            id,
            mandant,
            eingang,
            Optional.of(kopf),
            kopfdaten,
            Interchangestatus.DUBLETTE,
            "(eingang_id)",
            erfasstUm)
        ? Anlage.DUBLETTE
        : Anlage.VORHANDEN;
  }

  @Override
  public boolean ohneKopfAnlegen(
      UUID id, String mandant, UUID eingang, Interchangestatus status, Instant erfasstUm) {
    return eingangAnlegen(
        id, mandant, eingang, Optional.empty(), null, status, "(eingang_id)", erfasstUm);
  }

  private boolean eingangAnlegen(
      UUID id,
      String mandant,
      UUID eingang,
      Optional<Interchangekopf> kopf,
      byte[] kopfdaten,
      Interchangestatus status,
      String konfliktziel,
      Instant erfasstUm) {
    return jdbc.sql(
                """
                insert into edifact.interchange
                  (id, mandant_id, eingang_id, absender, empfaenger, referenz, richtung, status,
                   kopfdaten, erfasst_um)
                values (:id, :mandant, :eingang, :absender, :empfaenger, :referenz, 'EINGANG',
                        :status, :kopfdaten, :erfasstUm)
                on conflict %s do nothing
                """
                    .formatted(konfliktziel))
            .param("id", id)
            .param("mandant", mandant)
            .param("eingang", eingang)
            .param("absender", kopf.map(unb -> unb.absender().id()).orElse(null))
            .param("empfaenger", kopf.map(unb -> unb.empfaenger().id()).orElse(null))
            .param("referenz", kopf.map(Interchangekopf::referenz).orElse(null))
            .param("status", status.name())
            .param("kopfdaten", kopfdaten)
            .param("erfasstUm", Timestamp.from(erfasstUm))
            .update()
        == 1;
  }

  @Override
  public void nachrichtAnlegen(
      UUID id, String mandant, UUID interchange, Nachrichtenausschnitt ausschnitt) {
    jdbc.sql(
            """
            insert into edifact.nachricht
              (id, mandant_id, interchange_id, position, typ, kennung, referenz, dokumentennummer,
               status, rohdaten)
            values (:id, :mandant, :interchange, :position, :typ, :kennung, :referenz,
                    :dokumentennummer, 'GELESEN', :rohdaten)
            """)
        .param("id", id)
        .param("mandant", mandant)
        .param("interchange", interchange)
        .param("position", ausschnitt.position())
        .param("typ", ausschnitt.kennung().typ())
        .param("kennung", ausschnitt.kennungAlsText())
        .param("referenz", ausschnitt.referenz())
        .param("dokumentennummer", ausschnitt.dokumentennummer().orElse(null))
        .param("rohdaten", ausschnitt.rohdaten())
        .update();
    for (var vorfall : ausschnitt.geschaeftsvorfaelle()) {
      jdbc.sql(
              """
              insert into edifact.geschaeftsvorfall
                (id, mandant_id, nachricht_id, position, vorgangsnummer, pruefidentifikator)
              values (:id, :mandant, :nachricht, :position, :vorgangsnummer, :pruefidentifikator)
              """)
          .param("id", UUID.randomUUID())
          .param("mandant", mandant)
          .param("nachricht", id)
          .param("position", vorfall.position())
          .param(
              "vorgangsnummer",
              vorfall instanceof GelesenerGeschaeftsvorfall.Vorgang vorgang
                  ? vorgang.vorgangsnummer()
                  : null)
          .param("pruefidentifikator", vorfall.pruefidentifikator().orElse(null))
          .update();
    }
  }

  @Override
  public String naechsteDatenaustauschreferenz() {
    return jdbc.sql("select nextval('edifact.datenaustauschreferenz')")
        .query(Long.class)
        .single()
        .toString();
  }

  @Override
  public boolean ausgangAnlegen(
      UUID id,
      String mandant,
      UUID auftrag,
      String absender,
      String empfaenger,
      String referenz,
      Instant erfasstUm) {
    return jdbc.sql(
                """
                insert into edifact.interchange
                  (id, mandant_id, auftrag_id, absender, empfaenger, referenz, richtung, status,
                   erfasst_um)
                values (:id, :mandant, :auftrag, :absender, :empfaenger, :referenz, 'AUSGANG',
                        'VERSANDT', :erfasstUm)
                on conflict (auftrag_id) do nothing
                """)
            .param("id", id)
            .param("mandant", mandant)
            .param("auftrag", auftrag)
            .param("absender", absender)
            .param("empfaenger", empfaenger)
            .param("referenz", referenz)
            .param("erfasstUm", Timestamp.from(erfasstUm))
            .update()
        == 1;
  }

  @Override
  public Optional<Ausgehend> alsVersendet(String mandant, UUID auftrag, Instant versendetUm) {
    return jdbc.sql(
            """
            update edifact.interchange set versendet_um = :versendetUm
            where mandant_id = :mandant and auftrag_id = :auftrag and versendet_um is null
            returning id, referenz
            """)
        .param("versendetUm", Timestamp.from(versendetUm))
        .param("mandant", mandant)
        .param("auftrag", auftrag)
        .query((zeile, nummer) ->
            new Ausgehend(zeile.getObject("id", UUID.class), zeile.getString("referenz")))
        .optional();
  }

  @Override
  public Optional<UUID> auftragZu(
      String mandant, String absender, String empfaenger, String referenz) {
    return jdbc.sql(
            """
            select auftrag_id from edifact.interchange
            where mandant_id = :mandant and richtung = 'AUSGANG'
              and absender = :absender and empfaenger = :empfaenger and referenz = :referenz
            """)
        .param("mandant", mandant)
        .param("absender", absender)
        .param("empfaenger", empfaenger)
        .param("referenz", referenz)
        .query(UUID.class)
        .optional();
  }
}
