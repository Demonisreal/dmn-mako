package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LieferungsleserTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");
  private static final UUID NACHRICHT = UUID.fromString("6f1c2f1e-1d0b-4b4e-9d5a-0a1b2c3d4e5f");
  private static final UUID INTERCHANGE = UUID.fromString("0b9c8d7e-6f5a-4b3c-8d2e-1f0a9b8c7d6e");

  private final Testkennungen kennungen = new Testkennungen(13025);
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final MarktpartnerId msb = kennungen.codenummer();
  private final String mandant = lieferant.id();
  private final Messwertnachrichten nachrichten = new Messwertnachrichten(kennungen, JETZT);
  private final Lieferungsleser leser = new Lieferungsleser();

  @Test
  void lastgangDerMarktlokationMitZusatzangaben() {
    var malo = kennungen.malo();
    var mscons =
        nachrichten.lastgangMarktlokation(
            msb,
            lieferant,
            malo,
            List.of(
                nachrichten.ersatzwert(TAG.plusSeconds(900), new BigDecimal("1.000")),
                nachrichten.viertelstunde(TAG, new BigDecimal("1.250")),
                nachrichten.korrigiert(TAG.plusSeconds(1800), new BigDecimal("0.750"), "Z81")));

    var lieferung = (Lieferung.Lastganglieferung) gelesen(mscons);

    assertThat(lieferung.kopf())
        .isEqualTo(
            new Lieferungskopf(
                mandant,
                NACHRICHT,
                INTERCHANGE,
                "13025",
                msb.id(),
                mscons.dokumentennummer(),
                JETZT));
    assertThat(lieferung.meldepunkt()).isEqualTo(malo.id());
    assertThat(lieferung.uebertragungszeitraum())
        .isEqualTo(new Zeitraum(TAG, TAG.plusSeconds(2700)));
    var teil = lieferung.teile().getFirst();
    assertThat(teil.schluessel())
        .isEqualTo(
            new Zeitreihenschluessel(
                mandant, Messwertart.LASTGANG, malo.id(), Messwertnachrichten.OBIS_BEZUG, ""));
    assertThat(teil.einheit()).isEqualTo("KWH");
    assertThat(teil.zeitraum()).isEqualTo(new Zeitraum(TAG, TAG.plusSeconds(2700)));
    assertThat(teil.werte())
        .extracting(Viertelstundenwert::beginn, Viertelstundenwert::status)
        .containsExactly(
            tuple(TAG, Messwertstatus.WAHR),
            tuple(TAG.plusSeconds(900), Messwertstatus.ERSATZWERT),
            tuple(TAG.plusSeconds(1800), Messwertstatus.WAHR));
    assertThat(teil.werte().get(1).zusatzangaben())
        .containsExactly(
            new Zusatzangabe(TAG.plusSeconds(900), "Z32", "Z88"),
            new Zusatzangabe(TAG.plusSeconds(900), "Z40", "Z74"));
    assertThat(teil.werte().get(2).zusatzangaben())
        .containsExactly(new Zusatzangabe(TAG.plusSeconds(1800), "Z34", "Z81"));
  }

  @Test
  void lastgangDerMesslokationMitZweiKennzahlenErgibtZweiTeile() {
    var mscons =
        nachrichten.lastgangMesslokation(
            msb,
            lieferant,
            kennungen.melo(),
            TAG,
            List.of(BigDecimal.ONE, BigDecimal.TWO),
            List.of(BigDecimal.ZERO, BigDecimal.ONE));

    var lieferung = (Lieferung.Lastganglieferung) gelesen(mscons);

    assertThat(lieferung.teile())
        .extracting(teil -> teil.schluessel().obis())
        .containsExactly(Messwertnachrichten.OBIS_BEZUG, Messwertnachrichten.OBIS_EINSPEISUNG);
    assertThat(lieferung.teile()).allSatisfy(teil -> assertThat(teil.werte()).hasSize(2));
  }

  @Test
  void zaehlerstaendeMitHochUndNiedertarifTragenDasGeraet() {
    var melo = kennungen.melo();
    var mscons =
        nachrichten.zaehlerstaende(
            msb,
            lieferant,
            melo,
            "1ESY1160123456",
            TAG,
            LocalDate.of(2026, 11, 21),
            new BigDecimal("4711.0"),
            new BigDecimal("815.5"));

    var lieferung = (Lieferung.Zaehlerstandslieferung) gelesen(mscons);

    assertThat(lieferung.teile())
        .extracting(Lieferungsteil::schluessel)
        .containsExactly(
            new Zeitreihenschluessel(
                mandant,
                Messwertart.ZAEHLERSTAND,
                melo.id(),
                Messwertnachrichten.OBIS_HOCHTARIF,
                "1ESY1160123456"),
            new Zeitreihenschluessel(
                mandant,
                Messwertart.ZAEHLERSTAND,
                melo.id(),
                Messwertnachrichten.OBIS_NIEDERTARIF,
                "1ESY1160123456"));
    var stand = lieferung.teile().getFirst().werte().getFirst();
    assertThat(stand.zeitpunkt()).isEqualTo(TAG);
    assertThat(stand.wert()).isEqualByComparingTo("4711");
    assertThat(stand.ablesung()).contains(new Mscons.Ablesedatum(LocalDate.of(2026, 11, 21)));
    assertThat(lieferung.teile().getFirst().zeitraum()).isEqualTo(new Zeitraum(TAG, TAG));
  }

  @Test
  void energiemengeOhneUndMitAnforderungsreferenz() {
    var ende = Instant.parse("2026-11-30T23:00:00Z");
    var mscons =
        nachrichten.energiemenge(
            msb, lieferant, kennungen.malo(), "K-4711", TAG, ende, new BigDecimal("312.4"));

    var lieferung = (Lieferung.Energiemengenlieferung) gelesen(mscons);
    var korrektur = (Lieferung.Energiemengenlieferung) gelesen(mitAnforderung(mscons));

    assertThat(lieferung.korrekturenergiemenge()).isFalse();
    assertThat(korrektur.korrekturenergiemenge()).isTrue();
    assertThat(lieferung.teile().getFirst().zeitraum()).isEqualTo(new Zeitraum(TAG, ende));
    assertThat(lieferung.teile().getFirst().werte())
        .extracting(Energiemenge::wert)
        .containsExactly(new BigDecimal("312.4"));
  }

  @Test
  void energiemengenEinerKennzahlWerdenNachBeginnSortiert() {
    var mitte = Instant.parse("2026-11-26T23:00:00Z");
    var ende = Instant.parse("2026-11-30T23:00:00Z");
    var menge =
        nachrichten.energiemenge(
            msb, lieferant, kennungen.malo(), "K-4711", TAG, mitte, BigDecimal.ONE);
    var erste = menge.messreihen().getFirst().positionen().getFirst().werte().getFirst();
    var zweite =
        new Mscons.Messwert(
            Mscons.Messwertstatus.WAHRER_WERT,
            BigDecimal.TWO,
            Optional.of("KWH"),
            new Mscons.Messperiode(mitte, ende));
    var position =
        new Mscons.Position(
            1, Messwertnachrichten.OBIS_ENERGIEMENGE, "SRW", List.of(zweite, erste));

    var lieferung =
        (Lieferung.Energiemengenlieferung) gelesen(mitPositionen(menge, List.of(position)));

    assertThat(lieferung.teile().getFirst().werte())
        .extracting(Energiemenge::beginn)
        .containsExactly(TAG, mitte);
    assertThat(lieferung.teile().getFirst().zeitraum()).isEqualTo(new Zeitraum(TAG, ende));
  }

  @Test
  void stornoNenntDieStornierteDokumentennummer() {
    var original =
        nachrichten.energiemenge(
            msb,
            lieferant,
            kennungen.malo(),
            "K-4711",
            TAG,
            TAG.plusSeconds(86_400),
            BigDecimal.TEN);

    var storno = (Lieferung.Stornolieferung) gelesen(nachrichten.storno(original));

    assertThat(storno.stornierteDokumentennummer()).isEqualTo(original.dokumentennummer());
    assertThat(storno.kopf().pruefidentifikator()).isEqualTo("13006");
  }

  @Test
  void stornoOhneReferenzIstUnverwertbar() {
    var storno = nachrichten.storno(lastgang());
    var ohneReferenz =
        new Mscons(
            storno.kopf(),
            storno.dokumentenname(),
            storno.dokumentennummer(),
            "1",
            storno.nachrichtendatum(),
            storno.pruefidentifikator(),
            storno.absender(),
            storno.empfaenger(),
            storno.messreihen());

    assertThat(unverwertbar(ohneReferenz)).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void ohneMeldepunktOderMitZweien() {
    var lastgang = lastgang();
    var reihe = lastgang.messreihen().getFirst();
    var ohneId =
        new Mscons.Messreihe(
            Optional.empty(),
            reihe.uebertragungszeitraum(),
            Optional.empty(),
            Optional.empty(),
            reihe.positionen());

    assertThat(unverwertbar(mitReihen(lastgang, List.of())))
        .isEqualTo(Abweisungsgrund.MELDEPUNKT_FEHLT);
    assertThat(unverwertbar(mitReihen(lastgang, List.of(ohneId))))
        .isEqualTo(Abweisungsgrund.MELDEPUNKT_FEHLT);
    assertThat(unverwertbar(mitReihen(lastgang, List.of(reihe, reihe))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void zeitpunktUndZeitraumGemischtOderKeineWerte() {
    var gemischt =
        List.of(
            nachrichten.viertelstunde(TAG, BigDecimal.ONE),
            new Mscons.Messwert(
                Mscons.Messwertstatus.WAHRER_WERT,
                BigDecimal.ONE,
                Optional.empty(),
                new Mscons.Nutzungszeitpunkt(TAG)));

    assertThat(unverwertbar(mitWerten(gemischt))).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(unverwertbar(mitPositionen(List.of()))).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void statusAusserhalbDerVierIstUnverwertbar() {
    var vorschlag =
        new Mscons.Messwert(
            Mscons.Messwertstatus.VORSCHLAGSWERT,
            BigDecimal.ONE,
            Optional.empty(),
            new Mscons.Messperiode(TAG, TAG.plusSeconds(900)));

    assertThat(unverwertbar(mitWerten(List.of(vorschlag)))).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void pflichtangabenDerStatusangaben() {
    assertThat(
            unverwertbar(
                mitWerten(
                    List.of(
                        viertelstunde(Mscons.Messwertstatus.ERSATZWERT, sts("Z32", null, "Z88"))))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(
            unverwertbar(
                mitWerten(
                    List.of(
                        viertelstunde(Mscons.Messwertstatus.ERSATZWERT, sts("Z40", null, "Z74"))))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(
            unverwertbar(
                mitWerten(
                    List.of(
                        viertelstunde(Mscons.Messwertstatus.WAHRER_WERT, sts("Z33", null, null))))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(
            unverwertbar(
                mitWerten(
                    List.of(
                        viertelstunde(Mscons.Messwertstatus.WAHRER_WERT, sts("10", null, null))))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void messklassifizierungNimmtDenStatusAndereKategorienWerdenIgnoriert() {
    var wert =
        viertelstunde(
            Mscons.Messwertstatus.WAHRER_WERT, sts("10", "Z36", null), sts("Z31", null, "ZG3"));

    var lieferung = (Lieferung.Lastganglieferung) gelesen(mitWerten(List.of(wert)));

    assertThat(lieferung.teile().getFirst().werte().getFirst().zusatzangaben())
        .containsExactly(new Zusatzangabe(TAG, "10", "Z36"));
  }

  @Test
  void zweiEinheitenInEinemTeilWidersprechenSich() {
    var kwh = nachrichten.viertelstunde(TAG, BigDecimal.ONE);
    var ohneEinheit =
        new Mscons.Messwert(
            Mscons.Messwertstatus.WAHRER_WERT,
            BigDecimal.ONE,
            Optional.empty(),
            new Mscons.Messperiode(TAG.plusSeconds(900), TAG.plusSeconds(1800)));
    var kvarh =
        new Mscons.Messwert(
            Mscons.Messwertstatus.WAHRER_WERT,
            BigDecimal.ONE,
            Optional.of("K3"),
            new Mscons.Messperiode(TAG.plusSeconds(1800), TAG.plusSeconds(2700)));

    assertThat(gelesen(mitWerten(List.of(kwh, ohneEinheit)))).isNotNull();
    assertThat(unverwertbar(mitWerten(List.of(kwh, kvarh))))
        .isEqualTo(Abweisungsgrund.EINHEIT_WIDERSPRICHT);
  }

  @Test
  void dieselbeKennzahlZweimalIstUnverwertbar() {
    var position = lastgang().messreihen().getFirst().positionen().getFirst();

    assertThat(unverwertbar(mitPositionen(List.of(position, position))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void lastgangNurAufDemViertelstundenrasterUndOhneDoppelteViertelstunde() {
    var verschoben =
        new Mscons.Messwert(
            Mscons.Messwertstatus.WAHRER_WERT,
            BigDecimal.ONE,
            Optional.empty(),
            new Mscons.Messperiode(TAG.plusSeconds(60), TAG.plusSeconds(960)));
    var halbeStunde =
        new Mscons.Messwert(
            Mscons.Messwertstatus.WAHRER_WERT,
            BigDecimal.ONE,
            Optional.empty(),
            new Mscons.Messperiode(TAG, TAG.plusSeconds(1800)));
    var doppelt = nachrichten.viertelstunde(TAG, BigDecimal.ONE);

    assertThat(unverwertbar(mitWerten(List.of(verschoben))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(unverwertbar(mitWerten(List.of(halbeStunde))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
    assertThat(unverwertbar(mitWerten(List.of(doppelt, doppelt))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void zweiStaendeInEinerKennzahlSindUnverwertbar() {
    var stand =
        nachrichten.zaehlerstaende(
            msb,
            lieferant,
            kennungen.melo(),
            "G1",
            TAG,
            LocalDate.of(2026, 11, 21),
            BigDecimal.ONE,
            BigDecimal.TWO);
    var position = stand.messreihen().getFirst().positionen().getFirst();
    var doppelt =
        new Mscons.Position(
            1,
            position.kennzahl(),
            "SRW",
            List.of(position.werte().getFirst(), position.werte().getFirst()));

    assertThat(unverwertbar(mitPositionen(stand, List.of(doppelt))))
        .isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void energiemengeOhneDauerIstUnverwertbar() {
    var menge =
        nachrichten.energiemenge(msb, lieferant, kennungen.malo(), "K-1", TAG, TAG, BigDecimal.ONE);

    assertThat(unverwertbar(menge)).isEqualTo(Abweisungsgrund.UNVERWERTBAR);
  }

  @Test
  void gelesenTraegtDiePruefsummeDesInhalts() {
    var mscons = lastgang();

    var ergebnis = (Leseergebnis.Gelesen) leser.lesen(mscons, mandant, NACHRICHT, INTERCHANGE);

    assertThat(ergebnis.inhaltSha256()).isEqualTo(Inhaltspruefsumme.von(mscons)).hasSize(64);
  }

  private Mscons lastgang() {
    return nachrichten.lastgangMarktlokation(
        msb, lieferant, kennungen.malo(), TAG, List.of(BigDecimal.ONE, BigDecimal.TWO));
  }

  private Mscons mitWerten(List<Mscons.Messwert> werte) {
    return mitPositionen(
        List.of(new Mscons.Position(1, Messwertnachrichten.OBIS_BEZUG, "SRW", werte)));
  }

  private Mscons mitPositionen(List<Mscons.Position> positionen) {
    return mitPositionen(lastgang(), positionen);
  }

  private static Mscons mitPositionen(Mscons mscons, List<Mscons.Position> positionen) {
    var reihe = mscons.messreihen().getFirst();
    return mitReihen(
        mscons,
        List.of(
            new Mscons.Messreihe(
                reihe.meldepunkt(),
                reihe.uebertragungszeitraum(),
                reihe.geraetenummer(),
                reihe.konfigurationsId(),
                positionen)));
  }

  private static Mscons mitReihen(Mscons mscons, List<Mscons.Messreihe> reihen) {
    return new Mscons(
        mscons.kopf(),
        mscons.dokumentenname(),
        mscons.dokumentennummer(),
        mscons.nachrichtenfunktion(),
        mscons.nachrichtendatum(),
        mscons.pruefidentifikator(),
        mscons.stornoreferenz(),
        mscons.anforderungsreferenz(),
        mscons.absender(),
        mscons.empfaenger(),
        reihen);
  }

  private static Mscons mitAnforderung(Mscons mscons) {
    return new Mscons(
        mscons.kopf(),
        mscons.dokumentenname(),
        mscons.dokumentennummer(),
        mscons.nachrichtenfunktion(),
        mscons.nachrichtendatum(),
        mscons.pruefidentifikator(),
        Optional.empty(),
        Optional.of("AFN9523"),
        mscons.absender(),
        mscons.empfaenger(),
        mscons.messreihen());
  }

  private static Mscons.Messwert viertelstunde(
      Mscons.Messwertstatus status, Mscons.Statusangabe... angaben) {
    return new Mscons.Messwert(
        status,
        BigDecimal.ONE,
        Optional.of("KWH"),
        new Mscons.Messperiode(TAG, TAG.plusSeconds(900)),
        Optional.empty(),
        Optional.empty(),
        List.of(angaben));
  }

  private static Mscons.Statusangabe sts(String kategorie, String status, String anlass) {
    return new Mscons.Statusangabe(
        kategorie, Optional.ofNullable(status), Optional.ofNullable(anlass));
  }

  private Lieferung gelesen(Mscons mscons) {
    var ergebnis = leser.lesen(mscons, mandant, NACHRICHT, INTERCHANGE);
    assertThat(ergebnis).isInstanceOf(Leseergebnis.Gelesen.class);
    return ((Leseergebnis.Gelesen) ergebnis).lieferung();
  }

  private Abweisungsgrund unverwertbar(Mscons mscons) {
    var ergebnis = leser.lesen(mscons, mandant, NACHRICHT, INTERCHANGE);
    assertThat(ergebnis).isInstanceOf(Leseergebnis.Unverwertbar.class);
    return ((Leseergebnis.Unverwertbar) ergebnis).grund();
  }
}
