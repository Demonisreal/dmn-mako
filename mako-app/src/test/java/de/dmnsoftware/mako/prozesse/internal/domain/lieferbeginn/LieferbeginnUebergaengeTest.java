package de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.Uebergangstabelle;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Abgelehnt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Abgewiesen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.AntwortfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.AperakfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Bestaetigt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.ExistierendeZuordnung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.VersandfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Versendet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class LieferbeginnUebergaengeTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  private static final Uebergangstabelle TABELLE =
      Uebergangstabelle.laden("prozesse/lieferbeginn-uebergaenge.csv");

  static Stream<Arguments> zellen() {
    return Uebergangstabelle.kreuzprodukt(Lieferbeginnstatus.class, Lieferbeginnereignisart.class);
  }

  @Test
  void tabelleDecktGenauDasKreuzproduktAb() {
    assertThat(TABELLE.zellen())
        .hasSize(54)
        .containsExactlyInAnyOrderElementsOf(Uebergangstabelle.zellen(zellen()));
  }

  @ParameterizedTest(name = "{0} bei {1}")
  @MethodSource("zellen")
  void uebergangEntsprichtDerTabelle(Lieferbeginnstatus zustand, Lieferbeginnereignisart art) {
    var zeile = TABELLE.zeile(zustand, art);

    var schritt = imZustand(zustand).anwenden(muster(art), RECHNER);

    assertThat(schritt.ereignis().art()).isEqualTo(art);
    assertThat(schritt.von()).isEqualTo(zustand);
    assertThat(Uebergangstabelle.folge(schritt.uebergang()))
        .as(zeile.quelle())
        .isEqualTo(zeile.folge());
    assertThat(Uebergangstabelle.aktionen(schritt.aktionen()))
        .as(zeile.quelle())
        .isEqualTo(zeile.aktionen());
  }

  static Lieferbeginn imZustand(Lieferbeginnstatus zustand) {
    var vorgang =
        Lieferbeginn.anlegen(BEGINN, Instant.parse("2026-11-23T08:00:00Z"), RECHNER).vorgang();
    var weg =
        switch (zustand) {
          case ANGELEGT -> List.<Lieferbeginnereignisart>of();
          case GESENDET -> List.of(Lieferbeginnereignisart.VERSENDET);
          case ANERKANNT ->
              List.of(Lieferbeginnereignisart.VERSENDET, Lieferbeginnereignisart.ANERKANNT);
          case ZUGEORDNET ->
              List.of(
                  Lieferbeginnereignisart.VERSENDET,
                  Lieferbeginnereignisart.ANERKANNT,
                  Lieferbeginnereignisart.BESTAETIGT);
          case ABGELEHNT ->
              List.of(
                  Lieferbeginnereignisart.VERSENDET,
                  Lieferbeginnereignisart.ANERKANNT,
                  Lieferbeginnereignisart.ABGELEHNT);
          case ABGEWIESEN ->
              List.of(Lieferbeginnereignisart.VERSENDET, Lieferbeginnereignisart.ABGEWIESEN);
        };
    weg.forEach(art -> vorgang.anwenden(muster(art), RECHNER));
    assertThat(vorgang.status()).isEqualTo(zustand);
    return vorgang;
  }

  static Lieferbeginnereignis muster(Lieferbeginnereignisart art) {
    return switch (art) {
      case VERSENDET -> new Versendet(Instant.parse("2026-11-23T08:05:00Z"));
      case ANERKANNT -> new Anerkannt();
      case ABGEWIESEN -> new Abgewiesen();
      case EXISTIERENDE_ZUORDNUNG -> new ExistierendeZuordnung();
      case BESTAETIGT -> new Bestaetigt(BEGINN);
      case ABGELEHNT -> new Abgelehnt();
      case FRIST_VERSAND -> new VersandfristAbgelaufen();
      case FRIST_APERAK -> new AperakfristAbgelaufen();
      case FRIST_ANTWORT_NB -> new AntwortfristAbgelaufen();
    };
  }
}
