package de.dmnsoftware.mako.wechsel;

import static de.dmnsoftware.mako.wechsel.Marktsimulator.arten;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.wechsel.Lieferantenwechselumgebung.Lokation;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@MitMarktsimulator
class UebergangenerWiderspruchIT {

  private static final Instant UEBERTRAGUNG = Instant.parse("2026-11-03T09:00:00Z");
  private static final Instant NACH_BEENDIGUNGSFRIST = Instant.parse("2026-11-04T11:01:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 6);
  private static final Testkennungen KENNUNGEN = new Testkennungen(73);
  private static final MaloId MALO = KENNUNGEN.malo();
  private static final Lokation GEBUNDEN =
      new Lokation(
          MALO, KENNUNGEN.melo(), LocalDate.of(2025, 1, 1), Optional.of(LocalDate.of(2027, 6, 30)));

  private final Lieferantenwechselumgebung umgebung;
  private final JdbcClient jdbc;

  @Autowired
  UebergangenerWiderspruchIT(Lieferantenwechselumgebung umgebung, JdbcClient jdbc) {
    this.umgebung = umgebung;
    this.jdbc = jdbc;
  }

  @Test
  void beendigungNachBleibenderBelieferungEroeffnetDenVorgangWieder() {
    var markt = umgebung.starten(UEBERTRAGUNG, GEBUNDEN);
    markt.verhalten().umschalten(Widerspruchsmodus.UEBERGEHEN);
    markt.fremdanmeldung(MALO, BEGINN);
    umgebung.abholen();
    assertThat(umgebung.warteAuf(MALO, "WIDERSPROCHEN").entscheidung()).isEqualTo("A35");

    assertThat(arten(markt.takt())).containsExactly("APERAK");
    umgebung.abholen();
    umgebung.warteAufQuittung(MALO);
    umgebung.uhr().stellen(NACH_BEENDIGUNGSFRIST);
    umgebung.fristenlauf();
    var bleibt = umgebung.warteAuf(MALO, "BELIEFERUNG_BLEIBT");

    assertThat(arten(markt.takt())).contains("UTILMD");
    umgebung.abholen();

    var angekuendigt = umgebung.warteAuf(MALO, "ENDE_ANGEKUENDIGT");
    assertThat(angekuendigt.id()).isEqualTo(bleibt.id());
    assertThat(angekuendigt.ende()).contains(BEGINN);
    assertThat(umgebung.statusfolge(bleibt.id()))
        .containsExactly("WIDERSPROCHEN", "BELIEFERUNG_BLEIBT", "ENDE_ANGEKUENDIGT");
    assertThat(
            jdbc.sql("select abgeschlossen from prozesse.vorgang where id = :id")
                .param("id", bleibt.id())
                .query(Boolean.class)
                .single())
        .isFalse();
    assertThat(umgebung.warteAufKlaerfall("WIDERSPRUCH_UEBERGANGEN").bezug())
        .isEqualTo(bleibt.id());
    assertThat(umgebung.belieferungsende(MALO)).contains(BEGINN);
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() ->
            jdbc.sql(
                        "select count(*) from ereignisse.event_publication where completion_date is null")
                    .query(Long.class)
                    .single()
                == 0);
  }
}
