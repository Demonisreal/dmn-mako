package de.dmnsoftware.mako.wechsel;

import static de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.NETZBETREIBER;
import static de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.WIR;
import static de.dmnsoftware.mako.wechsel.Marktsimulator.arten;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.Testtokens;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@MitMarktsimulator
class LieferantenwechselIT {

  private static final Instant UEBERTRAGUNG = Instant.parse("2026-11-03T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 6);

  private final Lieferantenwechselumgebung umgebung;
  private final MockMvcTester mvc;
  private final JdbcClient jdbc;
  private final String issuer;

  @Autowired
  LieferantenwechselIT(
      Lieferantenwechselumgebung umgebung,
      MockMvcTester mvc,
      JdbcClient jdbc,
      OAuth2ResourceServerProperties eigenschaften) {
    this.umgebung = umgebung;
    this.mvc = mvc;
    this.jdbc = jdbc;
    this.issuer = eigenschaften.getJwt().getIssuerUri();
  }

  @Test
  void anmeldungUeberDieVertriebsschnittstelleWirdZugeordnet() {
    var kennungen = new Testkennungen(71);
    var malo = kennungen.malo();
    var melo = kennungen.melo();
    var markt = umgebung.startenZurAnmeldung(UEBERTRAGUNG, malo, melo, Optional.empty());
    var schluessel = UUID.randomUUID();

    var angenommen = anmelden(schluessel, anmeldung(malo, BEGINN, "K-API-1"));

    assertThat(angenommen).hasStatus(HttpStatus.ACCEPTED);
    var ort = angenommen.getResponse().getHeader(HttpHeaders.LOCATION);
    var vorgang = UUID.fromString(ort.substring(ort.lastIndexOf('/') + 1));
    umgebung.warteAuf(vorgang, "GESENDET");
    assertThat(jdbc.sql("select dateiname from transport.ausgang").query(String.class).list())
        .singleElement()
        .satisfies(datei -> assertThat(datei).startsWith("UTILMD_"));

    assertThat(arten(markt.takt())).containsExactlyInAnyOrder("APERAK", "UTILMD");
    umgebung.abholen();
    umgebung.warteAuf(vorgang, "ZUGEORDNET");

    assertThat(umgebung.statusfolge(vorgang)).startsWith("GESENDET").endsWith("ZUGEORDNET");
    assertThat(abfragen(ort)).bodyJson().extractingPath("$.stand").isEqualTo("BESTAETIGT");
    assertThat(melos(malo)).containsExactly(melo.id());

    var wiederholt = anmelden(schluessel, anmeldung(malo, BEGINN, "K-API-1"));
    assertThat(wiederholt).hasStatus(HttpStatus.ACCEPTED);
    assertThat(wiederholt.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(ort);
    assertThat(
            jdbc.sql("select count(*) from prozesse.vorgang where art = 'LIEFERBEGINN'")
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  private MvcTestResult anmelden(UUID schluessel, String inhalt) {
    return mvc.post()
        .uri("/api/vertrieb/lieferanmeldungen")
        .header(
            HttpHeaders.AUTHORIZATION, "Bearer " + Testtokens.fuer(issuer, WIR.id(), "vertrieb"))
        .header("Idempotency-Key", schluessel.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(inhalt)
        .exchange();
  }

  private MvcTestResult abfragen(String ort) {
    return mvc.get()
        .uri(ort)
        .header(
            HttpHeaders.AUTHORIZATION,
            "Bearer " + Testtokens.fuer(issuer, WIR.id(), "sachbearbeitung"))
        .exchange();
  }

  private String[] melos(MaloId malo) {
    return jdbc.sql("select melo_ids from prozesse.marktlokation where malo_id = :malo")
        .param("malo", malo.id())
        .query((zeile, nummer) -> (String[]) zeile.getArray("melo_ids").getArray())
        .single();
  }

  private static String anmeldung(MaloId malo, LocalDate beginn, String kundennummer) {
    return """
    {
      "malo": "%s",
      "netzbetreiber": "%s",
      "zuordnungsbeginn": "%s",
      "grund": "WECHSEL",
      "kundenart": "HAUSHALT",
      "kundennummer": "%s",
      "kunde": {"nachname": "Beispiel", "vorname": "Erika"},
      "korrespondenzanschrift": {
        "strasse": "Musterweg",
        "hausnummer": "12",
        "postleitzahl": "01234",
        "ort": "Musterstadt",
        "land": "DE"
      },
      "bilanzkreis": "11YMUSTER-BK-0001"
    }
    """
        .formatted(malo.id(), NETZBETREIBER.id(), beginn, kundennummer);
  }
}
