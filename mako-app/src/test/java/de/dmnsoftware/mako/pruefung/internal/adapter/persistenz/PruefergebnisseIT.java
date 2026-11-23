package de.dmnsoftware.mako.pruefung.internal.adapter.persistenz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.internal.application.Pruefergebnisse;
import de.dmnsoftware.mako.pruefung.internal.domain.Antwortzeile;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Frist;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Fehlerort;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.NichtGeprueft;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Verstoss;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
class PruefergebnisseIT {

  private static final Instant JETZT = Instant.parse("2026-10-05T09:20:00Z");

  @MockitoBean Nachrichten nachrichten;

  private final Pruefergebnisse ergebnisse;
  private final JdbcClient jdbc;

  @Autowired
  PruefergebnisseIT(Pruefergebnisse ergebnisse, JdbcClient jdbc) {
    this.ergebnisse = ergebnisse;
    this.jdbc = jdbc;
  }

  @Test
  void jeInterchangeUndNachrichtGenauEinErgebnis() {
    var interchange = UUID.randomUUID();
    var nachricht = UUID.randomUUID();

    assertThat(
            ergebnisse.anlegen(
                ergebnis(interchange, Optional.empty(), Pruefergebnis.Ergebnis.VERARBEITBAR)))
        .isTrue();
    assertThat(
            ergebnisse.anlegen(
                ergebnis(interchange, Optional.empty(), Pruefergebnis.Ergebnis.VERARBEITBAR)))
        .isFalse();
    assertThat(
            ergebnisse.anlegen(
                ergebnis(interchange, Optional.of(nachricht), Pruefergebnis.Ergebnis.AHB_FEHLER)))
        .isTrue();
    assertThat(
            ergebnisse.anlegen(
                ergebnis(interchange, Optional.of(nachricht), Pruefergebnis.Ergebnis.AHB_FEHLER)))
        .isFalse();
  }

  @Test
  void verstoesseUndAntwortenWerdenGespeichert() {
    var ergebnis =
        ergebnis(
            UUID.randomUUID(), Optional.of(UUID.randomUUID()), Pruefergebnis.Ergebnis.AHB_FEHLER);
    ergebnisse.anlegen(ergebnis);
    ergebnisse.anlegen(
        new Antwortzeile(
            UUID.randomUUID(),
            "demo",
            ergebnis.id(),
            Optional.of(UUID.randomUUID()),
            Antwortzeile.Art.APERAK_313,
            Optional.of("V1"),
            List.of("Z29", "Z35"),
            new Frist(JETZT.plusSeconds(2700), true),
            Optional.empty(),
            JETZT));

    var gespeichert =
        jdbc.sql(
                """
                select p.verstoesse ->> 0 as verstoss, p.nicht_geprueft ->> 0 as offen, a.fehlercodes[2] as code
                from pruefung.pruefergebnis p join pruefung.antwort a on a.pruefergebnis_id = p.id
                where p.id = :id
                """)
            .param("id", ergebnis.id())
            .query((zeile, nummer) ->
                List.of(
                    zeile.getString("verstoss"), zeile.getString("offen"), zeile.getString("code")))
            .single();
    assertThat(gespeichert.get(0))
        .contains("\"art\": \"PFLICHT_FEHLT\"")
        .contains("\"bedingung\": 2061");
    assertThat(gespeichert.get(1)).contains("\"grund\": \"extern\"");
    assertThat(gespeichert.get(2)).isEqualTo("Z35");
    assertThat(
            jdbc.sql("select toleranz from pruefung.antwort where pruefergebnis_id = :id")
                .param("id", ergebnis.id())
                .query(Boolean.class)
                .single())
        .isTrue();
  }

  @Test
  void klaerfallZeileTraegtGrundUndFristOhneAuftrag() {
    var ergebnis = ergebnis(UUID.randomUUID(), Optional.empty(), Pruefergebnis.Ergebnis.KLAERUNG);
    ergebnisse.anlegen(ergebnis);
    ergebnisse.anlegen(
        new Antwortzeile(
            UUID.randomUUID(),
            "demo",
            ergebnis.id(),
            Optional.empty(),
            Antwortzeile.Art.KLAERUNG,
            Optional.empty(),
            List.of(),
            new Frist(JETZT.plusSeconds(900), false),
            Optional.of(Klaerungsgrund.HUELLREGEL_VERLETZT),
            JETZT));

    var gespeichert =
        jdbc.sql(
                "select klaerungsgrund || ' ' || toleranz || ' ' || (auftrag_id is null)"
                    + " from pruefung.antwort where pruefergebnis_id = :id")
            .param("id", ergebnis.id())
            .query(String.class)
            .single();
    assertThat(gespeichert).isEqualTo("HUELLREGEL_VERLETZT false true");
  }

  @Test
  void klaerfallOhneGrundWirdAbgelehnt() {
    var ergebnis = ergebnis(UUID.randomUUID(), Optional.empty(), Pruefergebnis.Ergebnis.KLAERUNG);
    ergebnisse.anlegen(ergebnis);
    var ohneGrund =
        new Antwortzeile(
            UUID.randomUUID(),
            "demo",
            ergebnis.id(),
            Optional.empty(),
            Antwortzeile.Art.KLAERUNG,
            Optional.empty(),
            List.of(),
            new Frist(JETZT, false),
            Optional.empty(),
            JETZT);

    assertThatThrownBy(() -> ergebnisse.anlegen(ohneGrund))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void ohneRegelstandNurBeiSyntaxfehlerOderKlaerung() {
    var ohne =
        new Pruefergebnis(
            UUID.randomUUID(),
            "demo",
            UUID.randomUUID(),
            Optional.empty(),
            "UTILMD",
            Optional.empty(),
            Optional.empty(),
            Pruefergebnis.Ergebnis.VERARBEITBAR,
            List.of(),
            List.of(),
            JETZT,
            JETZT);

    assertThatThrownBy(() -> ergebnisse.anlegen(ohne))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private static Pruefergebnis ergebnis(
      UUID interchange, Optional<UUID> nachricht, Pruefergebnis.Ergebnis ergebnis) {
    return new Pruefergebnis(
        UUID.randomUUID(),
        "demo",
        interchange,
        nachricht,
        "UTILMD",
        Optional.of(LocalDate.of(2026, 10, 1)),
        Optional.of("2026-10-01@" + "0".repeat(64)),
        ergebnis,
        List.of(
            new Verstoss(
                Verstossart.PFLICHT_FEHLT,
                1,
                new Fehlerort("Marktlokation"),
                Optional.of(new BedingungsId(2061)),
                "92:6048")),
        List.of(new NichtGeprueft(1, Optional.of(new BedingungsId(33)), "Vorgang", "extern")),
        JETZT,
        JETZT);
  }
}
