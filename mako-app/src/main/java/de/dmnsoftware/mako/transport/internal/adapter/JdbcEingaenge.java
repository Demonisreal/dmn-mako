package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.api.Eingangsdateien;
import de.dmnsoftware.mako.transport.internal.application.Eingaenge;
import de.dmnsoftware.mako.transport.internal.domain.Eingang;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcEingaenge implements Eingaenge, Eingangsdateien {

  private final JdbcClient jdbc;

  JdbcEingaenge(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean anlegen(Eingang eingang, byte[] inhalt) {
    return jdbc.sql(
                """
                insert into transport.eingang
                  (id, mandant_id, quelle, empfangen_um, groesse, sha256, status, inhalt)
                values (:id, :mandant, :quelle, :empfangenUm, :groesse, :sha256, 'EMPFANGEN', :inhalt)
                on conflict (mandant_id, sha256) do nothing
                """)
            .param("id", eingang.id())
            .param("mandant", eingang.mandant())
            .param("quelle", eingang.quelle())
            .param("empfangenUm", Timestamp.from(eingang.empfangenUm()))
            .param("groesse", eingang.groesse())
            .param("sha256", eingang.sha256())
            .param("inhalt", inhalt)
            .update()
        == 1;
  }

  @Override
  public void zuGrossAnlegen(Eingang eingang) {
    jdbc.sql(
            """
            insert into transport.eingang
              (id, mandant_id, quelle, empfangen_um, groesse, status)
            values (:id, :mandant, :quelle, :empfangenUm, :groesse, 'ZU_GROSS')
            """)
        .param("id", eingang.id())
        .param("mandant", eingang.mandant())
        .param("quelle", eingang.quelle())
        .param("empfangenUm", Timestamp.from(eingang.empfangenUm()))
        .param("groesse", eingang.groesse())
        .update();
  }

  @Override
  public InputStream oeffnen(String mandant, UUID eingang) {
    var inhalt =
        jdbc.sql("select inhalt from transport.eingang where id = :id and mandant_id = :mandant")
            .param("id", eingang)
            .param("mandant", mandant)
            .query(byte[].class)
            .single();
    return new ByteArrayInputStream(inhalt);
  }
}
