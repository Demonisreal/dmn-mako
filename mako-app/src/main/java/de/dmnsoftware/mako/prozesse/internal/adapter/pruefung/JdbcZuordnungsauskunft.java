package de.dmnsoftware.mako.prozesse.internal.adapter.pruefung;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.prozesse.internal.application.Lieferendesuche;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcZuordnungsauskunft implements Zuordnungsauskunft, Lieferendesuche {

  private static final String VORGANG_UNBEKANNT = "Z33";
  private static final String LOKATION_UNBEKANNT = "Z10";
  private static final String NICHT_BELIEFERT = "Z18";
  private static final String ABSENDER_NICHT_ZUGEORDNET = "Z17";

  private final JdbcClient jdbc;

  JdbcZuordnungsauskunft(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Zuordnungsbefund pruefe(
      String mandant,
      Pruefidentifikator pid,
      MarktpartnerId absender,
      Optional<String> bezugsvorgang,
      Optional<MaloId> malo,
      LocalDate stichtag) {
    return switch (pid.alsText()) {
      case "55002", "55003", "55036" ->
          bezugsvorgang.filter(eigener -> eigenerVorgang(mandant, eigener)).isPresent()
              ? new Zuordnungsbefund.Zugeordnet()
              : new Zuordnungsbefund.NichtZugeordnet(VORGANG_UNBEKANNT);
      case "55010" -> {
        if (malo.filter(lokation -> beliefert(mandant, lokation, stichtag)).isEmpty()) {
          yield new Zuordnungsbefund.NichtZugeordnet(NICHT_BELIEFERT);
        }
        yield netzbetreiber(mandant, malo.get(), absender.id())
            ? new Zuordnungsbefund.Zugeordnet()
            : new Zuordnungsbefund.NichtZugeordnet(
                ABSENDER_NICHT_ZUGEORDNET,
                Optional.of(Klaerungsgrund.ABSENDER_NICHT_NETZBETREIBER));
      }
      case "55037" -> {
        if (malo.filter(lokation -> bekannt(mandant, lokation)).isEmpty()) {
          yield new Zuordnungsbefund.NichtZugeordnet(LOKATION_UNBEKANNT);
        }
        yield zuordenbar(mandant, malo.get().id(), absender.id(), stichtag).isPresent()
            ? new Zuordnungsbefund.Zugeordnet()
            : new Zuordnungsbefund.NichtZugeordnet(VORGANG_UNBEKANNT);
      }
      default -> new Zuordnungsbefund.NichtGeprueft("kein Lieferantenwechsel für " + pid.alsText());
    };
  }

  private boolean eigenerVorgang(String mandant, String vorgangsnummer) {
    return jdbc.sql(
                """
                select count(*) from prozesse.vorgang_referenz
                where mandant_id = :mandant and art = 'VORGANGSNUMMER_EIGEN' and partner = ''
                  and wert = :wert
                """)
            .param("mandant", mandant)
            .param("wert", vorgangsnummer)
            .query(Long.class)
            .single()
        > 0;
  }

  private boolean beliefert(String mandant, MaloId malo, LocalDate stichtag) {
    return jdbc.sql(
                """
                select count(*) from prozesse.belieferung b
                join prozesse.marktlokation m on m.id = b.marktlokation_id
                where m.mandant_id = :mandant and b.mandant_id = :mandant and m.malo_id = :malo
                  and b.status <> 'STORNIERT' and b.liefertage @> cast(:stichtag as date)
                """)
            .param("mandant", mandant)
            .param("malo", malo.id())
            .param("stichtag", stichtag)
            .query(Long.class)
            .single()
        > 0;
  }

  private boolean netzbetreiber(String mandant, MaloId malo, String absender) {
    return jdbc.sql(
                """
                select count(*) from prozesse.marktlokation
                where mandant_id = :mandant and malo_id = :malo and netzbetreiber = :absender
                """)
            .param("mandant", mandant)
            .param("malo", malo.id())
            .param("absender", absender)
            .query(Long.class)
            .single()
        > 0;
  }

  private boolean bekannt(String mandant, MaloId malo) {
    return jdbc.sql(
                "select count(*) from prozesse.marktlokation where mandant_id = :mandant and malo_id = :malo")
            .param("mandant", mandant)
            .param("malo", malo.id())
            .query(Long.class)
            .single()
        > 0;
  }

  @Override
  public Optional<UUID> zuordenbar(
      String mandant, String malo, String netzbetreiber, LocalDate ende) {
    return jdbc.sql(
            """
            select v.id from prozesse.vorgang v
            join prozesse.marktlokation m on m.id = v.marktlokation_id
            where v.mandant_id = :mandant and m.malo_id = :malo and v.art = 'LIEFERENDE'
              and v.gegenpartei = :netzbetreiber
              and (not v.abgeschlossen
                   or (v.status = 'BELIEFERUNG_BLEIBT' and v.zuordnungsbeginn = :ende))
            order by v.abgeschlossen, v.angelegt_um desc
            limit 1
            """)
        .param("mandant", mandant)
        .param("malo", malo)
        .param("netzbetreiber", netzbetreiber)
        .param("ende", ende)
        .query(UUID.class)
        .optional();
  }
}
