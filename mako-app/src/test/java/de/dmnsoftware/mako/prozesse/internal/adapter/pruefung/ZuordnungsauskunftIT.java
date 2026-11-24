package de.dmnsoftware.mako.prozesse.internal.adapter.pruefung;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.prozesse.Prozessattrappen;
import de.dmnsoftware.mako.prozesse.internal.application.Lieferendesuche;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class ZuordnungsauskunftIT {

  private static final Pruefidentifikator BEENDIGUNG = Pruefidentifikator.aus("55037");
  private static final Instant FRUEHER = Instant.parse("2025-03-01T09:00:00Z");
  private static final Instant SPAETER = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate ENDE = LocalDate.of(2026, 12, 1);
  private static final Zuordnungsbefund Z33 = new Zuordnungsbefund.NichtZugeordnet("Z33");

  private final Zuordnungsauskunft auskunft;
  private final Lieferendesuche lieferenden;
  private final JdbcClient jdbc;

  @Autowired
  ZuordnungsauskunftIT(Zuordnungsauskunft auskunft, Lieferendesuche lieferenden, JdbcClient jdbc) {
    this.auskunft = auskunft;
    this.lieferenden = lieferenden;
    this.jdbc = jdbc;
  }

  @Test
  void offenesLieferendeIstAuchMitAnderemDatumZugeordnet() {
    var malo = mitLieferende("ANTWORT_OFFEN", false, SPAETER);

    assertThat(pruefe(malo, NETZ, ENDE)).isInstanceOf(Zuordnungsbefund.Zugeordnet.class);
    assertThat(pruefe(malo, NETZ, ENDE.plusDays(3)))
        .isInstanceOf(Zuordnungsbefund.Zugeordnet.class);
  }

  @Test
  void bleibendeBelieferungZumAngefragtenEndeIstZugeordnet() {
    var malo = mitLieferende("BELIEFERUNG_BLEIBT", true, SPAETER);

    assertThat(pruefe(malo, NETZ, ENDE)).isInstanceOf(Zuordnungsbefund.Zugeordnet.class);
  }

  @Test
  void bleibendeBelieferungMitAnderemDatumIstZ33() {
    var malo = mitLieferende("BELIEFERUNG_BLEIBT", true, SPAETER);

    assertThat(pruefe(malo, NETZ, ENDE.plusDays(1))).isEqualTo(Z33);
  }

  @Test
  void bleibendeBelieferungEinesAnderenNetzbetreibersIstZ33() {
    var malo = mitLieferende("BELIEFERUNG_BLEIBT", true, SPAETER);

    assertThat(pruefe(malo, new Testkennungen(5).codenummer(), ENDE)).isEqualTo(Z33);
  }

  @Test
  void altesAbgeschlossenesLieferendeIstZ33() {
    var malo = mitLieferende("ABGESCHLOSSEN", true, FRUEHER);

    assertThat(pruefe(malo, NETZ, ENDE)).isEqualTo(Z33);
  }

  @Test
  void offenesGehtVorJuengererBleibenderBelieferung() {
    var malo = mitLieferende("ANTWORT_OFFEN", false, FRUEHER);
    var offen = vorgang(malo);
    lieferende(marktlokation(malo), "BELIEFERUNG_BLEIBT", true, SPAETER);

    assertThat(lieferenden.zuordenbar(MANDANT, malo.id(), NETZ.id(), ENDE)).contains(offen);
  }

  @Test
  void vonMehrerenBleibendenGewinntDasJuengste() {
    var malo = mitLieferende("BELIEFERUNG_BLEIBT", true, FRUEHER);
    var juengstes = lieferende(marktlokation(malo), "BELIEFERUNG_BLEIBT", true, SPAETER);

    assertThat(lieferenden.zuordenbar(MANDANT, malo.id(), NETZ.id(), ENDE)).contains(juengstes);
  }

  @Test
  void unbekannteMarktlokationIstZ10() {
    assertThat(pruefe(neueMalo(), NETZ, ENDE))
        .isEqualTo(new Zuordnungsbefund.NichtZugeordnet("Z10"));
  }

  private Zuordnungsbefund pruefe(MaloId malo, MarktpartnerId absender, LocalDate ende) {
    return auskunft.pruefe(
        MANDANT, BEENDIGUNG, absender, Optional.empty(), Optional.of(malo), ende);
  }

  private UUID vorgang(MaloId malo) {
    return jdbc.sql(
            "select v.id from prozesse.vorgang v join prozesse.marktlokation m"
                + " on m.id = v.marktlokation_id where m.malo_id = :malo")
        .param("malo", malo.id())
        .query(UUID.class)
        .single();
  }

  private MaloId mitLieferende(String status, boolean abgeschlossen, Instant angelegtUm) {
    var malo = neueMalo();
    var marktlokation = UUID.randomUUID();
    jdbc.sql(
            """
            insert into prozesse.marktlokation (id, mandant_id, malo_id, netzbetreiber, messtechnik, version)
            values (:id, :mandant, :malo, :netz, 'UNBEKANNT', 0)
            """)
        .param("id", marktlokation)
        .param("mandant", MANDANT)
        .param("malo", malo.id())
        .param("netz", NETZ.id())
        .update();
    lieferende(marktlokation, status, abgeschlossen, angelegtUm);
    return malo;
  }

  private UUID marktlokation(MaloId malo) {
    return jdbc.sql("select id from prozesse.marktlokation where malo_id = :malo")
        .param("malo", malo.id())
        .query(UUID.class)
        .single();
  }

  private UUID lieferende(
      UUID marktlokation, String status, boolean abgeschlossen, Instant angelegtUm) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into prozesse.vorgang
              (id, mandant_id, art, status, marktlokation_id, gegenpartei, zuordnungsbeginn,
               vorgangsnummer, schrittnummer, abgeschlossen, uebertragungstag_anmeldung,
               anfrage_eingegangen_um, messtechnik, entscheidung, entscheidung_code,
               antwort_quittiert, angelegt_um, geaendert_um, version)
            values (:id, :mandant, 'LIEFERENDE', :status, :marktlokation, :netz, date '2026-12-01',
                    :nummer, 0, :abgeschlossen, date '2026-11-23', :angelegt, 'UNBEKANNT',
                    'WIDERSPRUCH', 'A35', true, :angelegt, :angelegt, 0)
            """)
        .param("id", id)
        .param("mandant", MANDANT)
        .param("status", status)
        .param("marktlokation", marktlokation)
        .param("netz", NETZ.id())
        .param("nummer", "V" + id.toString().substring(0, 8))
        .param("abgeschlossen", abgeschlossen)
        .param("angelegt", Timestamp.from(angelegtUm))
        .update();
    return id;
  }
}
