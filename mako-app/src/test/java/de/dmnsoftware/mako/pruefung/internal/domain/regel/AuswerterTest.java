package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.FALSCH;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.UNBEKANNT;
import static de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit.WAHR;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat.Vergleichsart;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat.Wertquelle;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Ministruktur;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentbaum;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AuswerterTest {

  private static final String MALO = MaloId.mitPruefziffer("5123869678").id();
  private static final Instant EMPFANGEN = Instant.parse("2026-10-01T12:30:00Z");

  private final Segmentbaum baum =
      Ministruktur.baum(
          "UNH+1+UTILMD:D:11A:UN:S2.2",
          "BGM+E01+DOK1",
          "DTM+137:202610011200?+00:303",
          "NAD+MS+" + Ministruktur.ABSENDER + "::293",
          "NAD+MR+" + Ministruktur.EMPFAENGER + "::293",
          "IDE+24+V1",
          "DTM+92:202610312300?+00:303",
          "STS+7++E03+ZW0",
          "LOC+Z16+" + MALO,
          "RFF+Z13:55077",
          "SEQ+Z79+1",
          "PIA+5+X:Z11",
          "SEQ+Z79+2",
          "PIA+5+Y:Z11",
          "SEQ+ZH0+2",
          "IDE+24+V2",
          "STS+7++E03+ZW1",
          "RFF+Z13:55077");

  private final Gruppeninstanz ersterVorgang = baum.wurzel().gruppen().get(2);

  @Test
  void vorhandenImVorgangSiehtNurDenEigenenVorgang() {
    var zw0 = new Praedikat.Vorhanden(Segmentpfad.aus("STS+7++xxx+ZW0"), Bereich.VORGANG);
    var zweiterVorgang = baum.wurzel().gruppen().get(3);

    assertThat(werte(zw0, ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(zw0, zweiterVorgang)).isEqualTo(FALSCH);
    assertThat(werte(zw0, ersterVorgang.gruppen().get(2))).isEqualTo(WAHR);
  }

  @Test
  void alternativenUndKomponentenImMuster() {
    assertThat(werte(vorhanden("STS+7++E01/E03+ZW2/ZW0"), ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(vorhanden("PIA+5+Y:Z11"), ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(vorhanden("PIA+5+Z:Z11"), ersterVorgang)).isEqualTo(FALSCH);
  }

  @Test
  void keineUndUebertragungsdatei() {
    var keinZh0 =
        new Praedikat.Vorhanden(
            Segmentpfad.aus("SG8/SEQ+ZH0"), new Bereich(Bereich.Art.KEINE, Optional.of("SG8")));
    var testdatei =
        new Praedikat.Vorhanden(
            Segmentpfad.aus("UNB+UNOC:3"),
            new Bereich(Bereich.Art.UEBERTRAGUNGSDATEI, Optional.empty()));

    assertThat(werte(keinZh0, ersterVorgang)).isEqualTo(FALSCH);
    assertThat(werte(keinZh0, baum.wurzel().gruppen().get(3))).isEqualTo(WAHR);
    assertThat(werte(testdatei, ersterVorgang)).isEqualTo(WAHR);
  }

  @Test
  void dasselbeSegmentBrauchtEinSegment() {
    var mitTyp303 =
        new Praedikat.Vorhanden(
            Segmentpfad.aus("DTM+xxx:xxx:303"),
            new Bereich(Bereich.Art.DASSELBE_SEGMENT, Optional.empty()));
    var dtm92 = ersterVorgang.segmente().get(1);

    assertThat(Auswerter.werte(mitTyp303, stelle(ersterVorgang).im(dtm92))).isEqualTo(WAHR);
    assertThat(werte(mitTyp303, ersterVorgang)).isEqualTo(UNBEKANNT);
  }

  @Test
  void anzahlUndDiese() {
    var mehrAlsEinZ79 =
        new Praedikat.Anzahl(
            Segmentpfad.aus("SG8/SEQ+Z79"), Bereich.VORGANG, Vergleichsoperator.GROESSER, 1);
    var dieseSg8MitPia =
        new Praedikat.Anzahl(
            Segmentpfad.aus("PIA+5"),
            new Bereich(Bereich.Art.DIESE, Optional.of("SG8")),
            Vergleichsoperator.GLEICH,
            1);

    assertThat(werte(mehrAlsEinZ79, ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(dieseSg8MitPia, ersterVorgang.gruppen().get(2))).isEqualTo(WAHR);
    assertThat(werte(dieseSg8MitPia, ersterVorgang)).isEqualTo(FALSCH);
  }

  @Test
  void wertAnEinerStelleUndLaenge() {
    var zweiteStelle = new Praedikat.Wert(pfad("SG4/IDE+24/7402"), Set.of("1"), 2);
    var ganz = new Praedikat.Wert(pfad("SG4/IDE+24/7402"), Set.of("V1", "V3"), 0);

    assertThat(werte(zweiteStelle, ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(ganz, ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(new Praedikat.Laenge(pfad("SG5/LOC+Z16/3225"), 11), ersterVorgang))
        .isEqualTo(WAHR);
    assertThat(werte(new Praedikat.Laenge(pfad("SG5/LOC+Z16/3225"), 10), ersterVorgang))
        .isEqualTo(FALSCH);
    assertThat(
            werte(new Praedikat.Wert(new Wertquelle.EigenerWert(), Set.of("A"), 0), ersterVorgang))
        .isEqualTo(FALSCH);
  }

  @Test
  void wiederholtesDatenelementUeberVorkommen() {
    var zweitesVorkommen = Wertpfad.aus("SG4/STS+7/9013#2");

    assertThat(zweitesVorkommen.werte(ersterVorgang)).containsExactly("ZW0");
    assertThat(Wertpfad.aus("SG4/STS+7/9013").werte(ersterVorgang)).containsExactly("E03");
  }

  @ParameterizedTest
  @CsvSource({
    "202610011200+00, KLEINER_GLEICH, ZEITPUNKT, WAHR",
    "202610011201+00, KLEINER_GLEICH, ZEITPUNKT, FALSCH",
    "202610011400+02, KLEINER_GLEICH, ZEITPUNKT, WAHR",
    "202610012359+00, KLEINER_GLEICH, DATUM, WAHR",
    "202610020000+00, KLEINER_GLEICH, DATUM, FALSCH",
    "202610011200+00, GLEICH, TEXT, WAHR",
    "kaputt, KLEINER_GLEICH, ZEITPUNKT, UNBEKANNT",
  })
  void vergleichMitDemNachrichtendatum(
      String wert, Vergleichsoperator operator, Vergleichsart art, Wahrheit erwartet) {
    var praedikat =
        new Praedikat.Vergleich(
            new Wertquelle.EigenerWert(),
            operator,
            new Wertquelle.Pfad(Wertpfad.aus("DTM+137/2380"), Bereich.NACHRICHT),
            art);

    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert(wert))).isEqualTo(erwartet);
  }

  @Test
  void vergleichOhneGegenseiteIstUnbekannt() {
    var praedikat =
        new Praedikat.Vergleich(
            new Wertquelle.EigenerWert(),
            Vergleichsoperator.GLEICH,
            new Wertquelle.Pfad(Wertpfad.aus("SG4/DTM+93/2380"), Bereich.VORGANG),
            Vergleichsart.TEXT);

    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert("x"))).isEqualTo(UNBEKANNT);
  }

  @Test
  void zahlenvergleich() {
    var praedikat =
        new Praedikat.Vergleich(
            new Wertquelle.EigenerWert(),
            Vergleichsoperator.GROESSER,
            new Wertquelle.Pfad(Wertpfad.aus("SG8/SEQ+Z79/1050"), Bereich.VORGANG),
            Vergleichsart.ZAHL);

    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert("2,5"))).isEqualTo(WAHR);
    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert("1.5"))).isEqualTo(FALSCH);
    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert("x"))).isEqualTo(UNBEKANNT);
  }

  @Test
  void referenzAufEinProduktpaket() {
    var praedikat =
        new Praedikat.Referenz(
            new Wertquelle.Pfad(Wertpfad.aus("SG8/SEQ+ZH0/1050"), Bereich.VORGANG),
            Wertpfad.aus("SG8/SEQ+Z79/1050"),
            Bereich.VORGANG);
    var eigenerWert =
        new Praedikat.Referenz(
            new Wertquelle.EigenerWert(), Wertpfad.aus("SG8/SEQ+Z79/1050"), Bereich.VORGANG);

    assertThat(werte(praedikat, ersterVorgang)).isEqualTo(WAHR);
    assertThat(Auswerter.werte(eigenerWert, stelle(ersterVorgang).mitWert("3"))).isEqualTo(FALSCH);
    assertThat(werte(eigenerWert, ersterVorgang)).isEqualTo(UNBEKANNT);
  }

  @ParameterizedTest
  @CsvSource({
    "5, WAHR",
    "0, FALSCH",
    "-1, FALSCH",
    "x, FALSCH",
  })
  void formatGroesserNull(String wert, Wahrheit erwartet) {
    var praedikat =
        new Praedikat.Format(
            new Formatregel.Zahlbereich(Vergleichsoperator.GROESSER, BigDecimal.ZERO));

    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert(wert))).isEqualTo(erwartet);
  }

  @ParameterizedTest
  @CsvSource({
    "5, 0, WAHR",
    "5.0, 0, FALSCH",
    "'1,234', 3, WAHR",
    "1.2345, 3, FALSCH",
    "abc, 3, FALSCH",
  })
  void nachkommastellen(String wert, int hoechstens, Wahrheit erwartet) {
    var praedikat = new Praedikat.Format(new Formatregel.Nachkommastellen(hoechstens));

    assertThat(Auswerter.werte(praedikat, stelle(ersterVorgang).mitWert(wert))).isEqualTo(erwartet);
  }

  @Test
  void weitereFormate() {
    var stelle = stelle(ersterVorgang);

    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Endung("+00")),
                stelle.mitWert("202610312300+00")))
        .isEqualTo(WAHR);
    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Endung("+00")),
                stelle.mitWert("202610312300+01")))
        .isEqualTo(FALSCH);
    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Ausschnitt(9, 12, "2300")),
                stelle.mitWert("202610312300+00")))
        .isEqualTo(WAHR);
    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Ausschnitt(9, 12, "2200")),
                stelle.mitWert("2026103123")))
        .isEqualTo(FALSCH);
    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Grossbuchstaben()), stelle.mitWert("ABC 1")))
        .isEqualTo(WAHR);
    assertThat(
            Auswerter.werte(
                new Praedikat.Format(new Formatregel.Grossbuchstaben()), stelle.mitWert("Abc")))
        .isEqualTo(FALSCH);
    assertThat(Auswerter.werte(new Praedikat.Format(new Formatregel.Grossbuchstaben()), stelle))
        .isEqualTo(UNBEKANNT);
  }

  @Test
  void kennungsformate() {
    var malo = new Praedikat.Kennungsformat(Praedikat.Kennungsart.MARKTLOKATION);
    var melo = new Praedikat.Kennungsformat(Praedikat.Kennungsart.MESSLOKATION);
    var falschePruefziffer =
        MALO.substring(0, 10) + (MALO.charAt(10) == '9' ? '0' : (char) (MALO.charAt(10) + 1));

    assertThat(Auswerter.werte(malo, stelle(ersterVorgang).mitWert(MALO))).isEqualTo(WAHR);
    assertThat(Auswerter.werte(malo, stelle(ersterVorgang).mitWert(falschePruefziffer)))
        .isEqualTo(FALSCH);
    assertThat(Auswerter.werte(melo, stelle(ersterVorgang).mitWert("DE" + "0".repeat(31))))
        .isEqualTo(WAHR);
    assertThat(Auswerter.werte(melo, stelle(ersterVorgang).mitWert(MALO))).isEqualTo(FALSCH);
  }

  @ParameterizedTest
  @CsvSource({
    "202603282300+00, false, WAHR",
    "202603292200+00, true, WAHR",
    "202603292200+00, false, FALSCH",
    "202610242200+00, true, WAHR",
    "202610252300+00, false, WAHR",
    "202610252300+00, true, FALSCH",
    "202610252300, true, UNBEKANNT",
    "202803252300+00, false, WAHR",
    "202803262200+00, true, UNBEKANNT",
    "202803262200+00, false, UNBEKANNT",
    "202510252200+00, true, UNBEKANNT",
  })
  void zeitzoneAnDenUmstellungstagen(String wert, boolean sommerzeit, Wahrheit erwartet) {
    assertThat(
            Auswerter.werte(
                new Praedikat.Zeitzone(sommerzeit, Ausdruecke.ZEITTABELLE),
                stelle(ersterVorgang).mitWert(wert)))
        .isEqualTo(erwartet);
  }

  @Test
  void genauEinmalJeVorgang() {
    var jeVorgang = new Praedikat.GenauEinmalJe(Segmentpfad.aus("SG4/IDE+24"));
    var sg5 = ersterVorgang.gruppen().getFirst().definition();
    var sg8 = ersterVorgang.gruppen().get(2).definition();

    assertThat(Auswerter.werte(jeVorgang, stelle(ersterVorgang).fuer(sg5))).isEqualTo(WAHR);
    assertThat(Auswerter.werte(jeVorgang, stelle(ersterVorgang).fuer(sg8))).isEqualTo(FALSCH);
    assertThat(Auswerter.werte(jeVorgang, stelle(baum.wurzel().gruppen().get(3)).fuer(sg5)))
        .isEqualTo(FALSCH);
    assertThat(Auswerter.werte(jeVorgang, stelle(ersterVorgang))).isEqualTo(UNBEKANNT);
    var stsJeVorgang = ersterVorgang.segmente().get(2).definition();
    assertThat(Auswerter.werte(jeVorgang, stelle(ersterVorgang).fuer(stsJeVorgang)))
        .isEqualTo(WAHR);
  }

  @Test
  void jeProduktpaketGenauEinmal() {
    var praedikat =
        new Praedikat.JeWertGenauEinmal(
            Wertpfad.aus("SG8/SEQ+Z79/1050"), Wertpfad.aus("SG8/SEQ+ZH0/1050"));

    assertThat(werte(praedikat, ersterVorgang)).isEqualTo(FALSCH);
    assertThat(werte(praedikat, baum.wurzel().gruppen().get(3))).isEqualTo(WAHR);
  }

  @ParameterizedTest
  @CsvSource({
    "202610011230+00, WAHR",
    "202610011231+00, FALSCH",
    "20261001, UNBEKANNT",
  })
  void nichtNachDemEmpfang(String wert, Wahrheit erwartet) {
    assertThat(
            Auswerter.werte(new Praedikat.Empfangszeitpunkt(), stelle(ersterVorgang).mitWert(wert)))
        .isEqualTo(erwartet);
  }

  @Test
  void externeUndNichtPruefbareBleibenUnbekannt() {
    assertThat(werte(new Praedikat.Extern("Codeliste der Konfigurationen"), ersterVorgang))
        .isEqualTo(UNBEKANNT);
    assertThat(werte(new Praedikat.NichtPruefbar("Wenn bekannt"), ersterVorgang))
        .isEqualTo(UNBEKANNT);
  }

  @Test
  void verknuepfteGrundpraedikate() {
    var wahr = vorhanden("IDE+24");
    var falsch = vorhanden("IDE+25");
    var offen = new Praedikat.Extern("extern");

    assertThat(werte(new Praedikat.Alle(List.of(wahr, offen)), ersterVorgang)).isEqualTo(UNBEKANNT);
    assertThat(werte(new Praedikat.Alle(List.of(falsch, offen)), ersterVorgang)).isEqualTo(FALSCH);
    assertThat(werte(new Praedikat.Eines(List.of(wahr, offen)), ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(new Praedikat.Eines(List.of(falsch, falsch)), ersterVorgang))
        .isEqualTo(FALSCH);
    assertThat(werte(new Praedikat.Keins(List.of(falsch)), ersterVorgang)).isEqualTo(WAHR);
    assertThat(werte(new Praedikat.Keins(List.of(falsch, wahr)), ersterVorgang)).isEqualTo(FALSCH);
    assertThat(werte(new Praedikat.Keins(List.of(offen)), ersterVorgang)).isEqualTo(UNBEKANNT);
  }

  private Pruefstelle stelle(Gruppeninstanz instanz) {
    return new Pruefstelle(
        baum, instanz, Ministruktur.rohling("UNH+1+UTILMD:D:11A:UN:S2.2").unb(), EMPFANGEN);
  }

  private Wahrheit werte(Praedikat praedikat, Gruppeninstanz instanz) {
    return Auswerter.werte(praedikat, stelle(instanz));
  }

  private static Praedikat vorhanden(String muster) {
    return new Praedikat.Vorhanden(Segmentpfad.aus(muster), Bereich.VORGANG);
  }

  private static Wertquelle pfad(String text) {
    return new Wertquelle.Pfad(Wertpfad.aus(text), Bereich.VORGANG);
  }
}
