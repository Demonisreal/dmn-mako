package de.dmnsoftware.mako.pruefung.internal.adapter.persistenz;

import de.dmnsoftware.mako.pruefung.internal.application.Pruefergebnisse;
import de.dmnsoftware.mako.pruefung.internal.domain.Antwortzeile;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcPruefergebnisse implements Pruefergebnisse {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcPruefergebnisse(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public boolean anlegen(Pruefergebnis ergebnis) {
    return jdbc.sql(
                """
                insert into pruefung.pruefergebnis
                  (id, mandant_id, interchange_id, nachricht_id, nachrichtentyp, formatversion, regelstand,
                   ergebnis, verstoesse, nicht_geprueft, empfangen_um, geprueft_um)
                values
                  (:id, :mandant, :interchange, :nachricht, :typ, :formatversion, :regelstand,
                   :ergebnis, cast(:verstoesse as jsonb), cast(:offen as jsonb), :empfangen, :geprueft)
                on conflict on constraint pruefergebnis_einmal do nothing
                """)
            .param("id", ergebnis.id())
            .param("mandant", ergebnis.mandant())
            .param("interchange", ergebnis.interchange())
            .param("nachricht", ergebnis.nachricht().orElse(null))
            .param("typ", ergebnis.nachrichtentyp())
            .param("formatversion", ergebnis.formatversion().orElse(null))
            .param("regelstand", ergebnis.regelstand().orElse(null))
            .param("ergebnis", ergebnis.ergebnis().name())
            .param("verstoesse", verstoesse(ergebnis))
            .param("offen", nichtGeprueft(ergebnis))
            .param("empfangen", Timestamp.from(ergebnis.empfangenUm()))
            .param("geprueft", Timestamp.from(ergebnis.geprueftUm()))
            .update()
        == 1;
  }

  @Override
  public void anlegen(Antwortzeile antwort) {
    jdbc.sql(
            """
            insert into pruefung.antwort
              (id, mandant_id, pruefergebnis_id, auftrag_id, art, vorgangsnummer, fehlercodes, faellig_bis,
               toleranz, klaerungsgrund, erzeugt_um)
            values
              (:id, :mandant, :pruefergebnis, :auftrag, :art, :vorgangsnummer, :fehlercodes, :faellig,
               :toleranz, :klaerung, :erzeugt)
            """)
        .param("id", antwort.id())
        .param("mandant", antwort.mandant())
        .param("pruefergebnis", antwort.pruefergebnis())
        .param("auftrag", antwort.auftrag().orElse(null))
        .param("art", antwort.art().name())
        .param("vorgangsnummer", antwort.vorgangsnummer().orElse(null))
        .param("fehlercodes", antwort.fehlercodes().toArray(String[]::new))
        .param("faellig", Timestamp.from(antwort.frist().faelligBis()))
        .param("toleranz", antwort.frist().toleranz())
        .param("klaerung", antwort.klaerung().map(Enum::name).orElse(null))
        .param("erzeugt", Timestamp.from(antwort.erzeugtUm()))
        .update();
  }

  private String verstoesse(Pruefergebnis ergebnis) {
    List<Map<String, Object>> eintraege =
        ergebnis.verstoesse().stream()
            .map(verstoss -> {
              Map<String, Object> eintrag = new LinkedHashMap<>();
              eintrag.put("art", verstoss.art().name());
              eintrag.put("geschaeftsvorfall", verstoss.geschaeftsvorfall());
              eintrag.put("ort", verstoss.ort().teile());
              verstoss.bedingung().ifPresent(id -> eintrag.put("bedingung", id.nummer()));
              eintrag.put("fundstelle", verstoss.fundstelle());
              return eintrag;
            })
            .toList();
    return json.writeValueAsString(eintraege);
  }

  private String nichtGeprueft(Pruefergebnis ergebnis) {
    List<Map<String, Object>> eintraege =
        ergebnis.nichtGeprueft().stream()
            .map(offen -> {
              Map<String, Object> eintrag = new LinkedHashMap<>();
              eintrag.put("geschaeftsvorfall", offen.geschaeftsvorfall());
              offen.bedingung().ifPresent(id -> eintrag.put("bedingung", id.nummer()));
              eintrag.put("ort", offen.ort());
              eintrag.put("grund", offen.grund());
              return eintrag;
            })
            .toList();
    return json.writeValueAsString(eintraege);
  }
}
