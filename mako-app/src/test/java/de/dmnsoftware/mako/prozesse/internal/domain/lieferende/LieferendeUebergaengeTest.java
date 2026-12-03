package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.Uebergangstabelle;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortAbgewiesen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortVersendet;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AperakfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungEingegangen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungsfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.SchlusswertEingegangen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.SchlusswertfristAbgelaufen;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class LieferendeUebergaengeTest {

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  private static final Uebergangstabelle TABELLE =
      Uebergangstabelle.laden("prozesse/lieferende-uebergaenge.csv");

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  static Stream<Arguments> zellen() {
    return Uebergangstabelle.kreuzprodukt(Lieferendestatus.class, Lieferendeereignisart.class);
  }

  @Test
  void tabelleDecktGenauDasKreuzproduktAb() {
    assertThat(TABELLE.zellen())
        .hasSize(63)
        .containsExactlyInAnyOrderElementsOf(Uebergangstabelle.zellen(zellen()));
  }

  @ParameterizedTest(name = "{0} bei {1}")
  @MethodSource("zellen")
  void uebergangEntsprichtDerTabelle(Lieferendestatus zustand, Lieferendeereignisart art) {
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

  static Lieferende imZustand(Lieferendestatus zustand) {
    var widerspruch =
        zustand == Lieferendestatus.WIDERSPROCHEN || zustand == Lieferendestatus.BELIEFERUNG_BLEIBT;
    var vorgang = Lieferende.eroeffnen(anfrage(widerspruch), RECHNER).vorgang();
    var weg =
        switch (zustand) {
          case ANTWORT_OFFEN -> List.<Lieferendeereignisart>of();
          case ZUGESTIMMT, WIDERSPROCHEN -> List.of(Lieferendeereignisart.ANTWORT_VERSENDET);
          case ZUSTIMMUNG_FINGIERT -> List.of(Lieferendeereignisart.FRIST_ANTWORT_LFA);
          case ENDE_ANGEKUENDIGT ->
              List.of(
                  Lieferendeereignisart.ANTWORT_VERSENDET,
                  Lieferendeereignisart.BEENDIGUNG_EINGEGANGEN);
          case BELIEFERUNG_BLEIBT ->
              List.of(
                  Lieferendeereignisart.ANTWORT_VERSENDET, Lieferendeereignisart.FRIST_BEENDIGUNG);
          case ABGESCHLOSSEN ->
              List.of(
                  Lieferendeereignisart.ANTWORT_VERSENDET,
                  Lieferendeereignisart.BEENDIGUNG_EINGEGANGEN,
                  Lieferendeereignisart.SCHLUSSWERT_EINGEGANGEN);
        };
    weg.forEach(art -> vorgang.anwenden(muster(art), RECHNER));
    assertThat(vorgang.status()).isEqualTo(zustand);
    return vorgang;
  }

  static Beendigungsanfrage anfrage(boolean vertragsbindung) {
    return new Beendigungsanfrage(
        Instant.parse("2026-11-23T14:00:00Z"),
        LocalDate.of(2026, 11, 23),
        BEGINN,
        vertragsbindung ? Optional.of(LocalDate.of(2027, 3, 31)) : Optional.empty(),
        Messtechnik.IMS);
  }

  static Lieferendeereignis muster(Lieferendeereignisart art) {
    return switch (art) {
      case ANTWORT_VERSENDET -> new AntwortVersendet(Instant.parse("2026-11-23T14:00:05Z"));
      case ANERKANNT -> new Anerkannt();
      case ANTWORT_ABGEWIESEN -> new AntwortAbgewiesen();
      case BEENDIGUNG_EINGEGANGEN -> new BeendigungEingegangen(BEGINN);
      case SCHLUSSWERT_EINGEGANGEN -> new SchlusswertEingegangen();
      case FRIST_ANTWORT_LFA -> new AntwortfristAbgelaufen();
      case FRIST_APERAK -> new AperakfristAbgelaufen();
      case FRIST_BEENDIGUNG -> new BeendigungsfristAbgelaufen();
      case FRIST_SCHLUSSWERT -> new SchlusswertfristAbgelaufen();
    };
  }
}
