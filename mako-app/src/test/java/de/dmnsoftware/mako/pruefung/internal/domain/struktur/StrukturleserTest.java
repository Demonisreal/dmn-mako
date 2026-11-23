package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import static de.dmnsoftware.mako.pruefung.internal.domain.struktur.Ministruktur.ABSENDER;
import static de.dmnsoftware.mako.pruefung.internal.domain.struktur.Ministruktur.EMPFAENGER;
import static de.dmnsoftware.mako.pruefung.internal.domain.struktur.Ministruktur.baum;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StrukturleserTest {

  static final String[] GUELTIG = {
    "UNH+1+UTILMD:D:11A:UN:S2.2",
    "BGM+E01+DOK1",
    "DTM+137:202610011200?+00:303",
    "NAD+MS+" + ABSENDER + "::293",
    "NAD+MR+" + EMPFAENGER + "::293",
    "IDE+24+V1",
    "DTM+92:202610312300?+00:303",
    "STS+7++E03+ZW0",
    "LOC+Z16+51238696788",
    "RFF+Z13:55077",
    "SEQ+Z79+1",
    "PIA+5+X:Z11",
    "CCI+Z66",
    "CAV+ZH9:9991000002420",
    "SEQ+ZH0+1",
  };

  @Test
  void gueltigeNachrichtErgibtGruppeninstanzen() {
    var baum = baum(GUELTIG);

    assertThat(baum.befunde()).isEmpty();
    var wurzel = baum.wurzel();
    assertThat(wurzel.segmente())
        .extracting(v -> v.segment().tag())
        .containsExactly("UNH", "BGM", "DTM");
    assertThat(wurzel.gruppen())
        .extracting(Gruppeninstanz::name)
        .containsExactly("SG2", "SG2", "SG4");
    var vorgang = wurzel.gruppen().get(2);
    assertThat(vorgang.segmente()).extracting(Segmentvorkommen::position).containsExactly(6, 7, 8);
    assertThat(vorgang.gruppen())
        .extracting(Gruppeninstanz::name)
        .containsExactly("SG5", "SG6", "SG8", "SG8");
    var produkt = vorgang.gruppen().get(2);
    assertThat(produkt.ausloeser().definition().nr()).isEqualTo("00011");
    assertThat(produkt.gruppen())
        .singleElement()
        .satisfies(sg10 -> {
          assertThat(sg10.segmente())
              .extracting(v -> v.definition().nr())
              .containsExactly("00013", "00014");
          assertThat(sg10.eltern()).contains(produkt);
          assertThat(sg10.vorgang(baum.struktur())).isSameAs(vorgang);
          assertThat(sg10.naechste("SG8")).contains(produkt);
          assertThat(sg10.wurzel()).isSameAs(wurzel);
        });
    assertThat(wurzel.alleSegmente()).hasSize(GUELTIG.length);
  }

  @Test
  void ohneVorgangsgruppeIstDieNachrichtDerVorgang() {
    var struktur = new Migstruktur("UTILMD", Optional.empty(), Ministruktur.UTILMD.inhalt());
    var baum = new Strukturleser(struktur).lies(Ministruktur.rohling(GUELTIG));

    var sg10 = baum.wurzel().gruppen().get(2).gruppen().get(2).gruppen().getFirst();
    assertThat(sg10.vorgang(struktur)).isSameAs(baum.wurzel());
  }

  @Test
  void segmenteDesselbenTagsDuerfenSichVertauschen() {
    var baum =
        baum(
            mit(
                ersetzt(GUELTIG, 6, "DTM+93:202611302300?+00:303"),
                7,
                "DTM+92:202610312300?+00:303"));

    assertThat(baum.befunde()).isEmpty();
  }

  @Test
  void gruppenMitGleichemNamenDuerfenSichAbwechseln() {
    var baum = baum(mit(GUELTIG, 15, "SEQ+Z79+2", "PIA+5+Y:Z11"));

    assertThat(baum.befunde()).isEmpty();
    assertThat(baum.wurzel().gruppen().get(2).gruppen())
        .extracting(instanz -> instanz.ausloeser().definition().nr())
        .containsExactly("00009", "00010", "00011", "00015", "00011");
  }

  @Test
  void neuerVorgangSchliesstAlleOffenenGruppen() {
    var baum = baum(mit(GUELTIG, 15, "IDE+24+V2", "RFF+Z13:55078"));

    assertThat(baum.befunde()).isEmpty();
    assertThat(baum.wurzel().gruppen())
        .extracting(Gruppeninstanz::name)
        .containsExactly("SG2", "SG2", "SG4", "SG4");
    assertThat(baum.wurzel().gruppen().get(3).gruppen())
        .extracting(Gruppeninstanz::name)
        .containsExactly("SG6");
  }

  @Test
  void segmentHinterSeinerStelleIstNichtErlaubt() {
    var baum = baum(mit(GUELTIG, 6, "BGM+E01+DOK2"));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.SEGMENT_NICHT_ERLAUBT, 7, "BGM", 0, 0));
    assertThat(baum.wurzel().alleSegmente()).hasSize(GUELTIG.length);
  }

  @Test
  void unbekanntesSegmentIstNichtErlaubt() {
    var baum = baum(mit(GUELTIG, 3, "FTX+AAO"));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.SEGMENT_NICHT_ERLAUBT, 4, "FTX", 0, 0));
  }

  @Test
  void zuOftWiederholtesSegment() {
    var baum = baum(mit(GUELTIG, 3, "DTM+137:202610011201?+00:303"));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.SEGMENT_ZU_OFT, 4, "DTM", 0, 0));
  }

  @Test
  void zuOftWiederholteGruppe() {
    var zusaetzlich = new String[9];
    Arrays.fill(zusaetzlich, "RFF+Z13:55077");
    var baum = baum(mit(GUELTIG, 10, zusaetzlich));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.GRUPPE_ZU_OFT, 19, "RFF", 0, 0));
  }

  @Test
  void fehlendesPflichtsegmentUndFehlendePflichtgruppe() {
    var ohne = new ArrayList<>(List.of(GUELTIG));
    ohne.remove("RFF+Z13:55077");
    ohne.remove("BGM+E01+DOK1");
    var baum = baum(ohne.toArray(String[]::new));

    assertThat(baum.befunde())
        .containsExactlyInAnyOrder(
            new Strukturbefund(Strukturfehler.SEGMENT_FEHLT, 13, "RFF", 0, 0),
            new Strukturbefund(Strukturfehler.SEGMENT_FEHLT, 13, "BGM", 0, 0));
  }

  @Test
  void leereNachrichtMeldetAllePflichtteile() {
    var baum = baum("UNH+1+UTILMD:D:11A:UN:S2.2");

    assertThat(baum.befunde())
        .extracting(Strukturbefund::tag)
        .containsExactlyInAnyOrder("BGM", "DTM", "NAD", "IDE");
  }

  @Test
  void fehlendesPflichtelement() {
    var baum = baum(ersetzt(GUELTIG, 5, "IDE+24"));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.ELEMENT_FEHLT, 6, "IDE", 3, 1));
  }

  @Test
  void wertNichtImWertevorrat() {
    var baum = baum(ersetzt(GUELTIG, 1, "BGM+Z99+DOK1"));

    assertThat(baum.befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.WERT_NICHT_ERLAUBT, 2, "BGM", 2, 1));
  }

  @Test
  void formatverstoesseImElement() {
    assertThat(baum(ersetzt(GUELTIG, 9, "RFF+Z13:5507A")).befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.ZEICHENART_FALSCH, 10, "RFF", 2, 2));
    assertThat(baum(ersetzt(GUELTIG, 9, "RFF+Z13:550770")).befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.ZU_LANG, 10, "RFF", 2, 2));
    assertThat(baum(ersetzt(GUELTIG, 9, "RFF+Z13:5507")).befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.ZU_KURZ, 10, "RFF", 2, 2));
    assertThat(baum(ersetzt(GUELTIG, 5, "IDE+24+" + "V".repeat(36))).befunde())
        .containsExactly(new Strukturbefund(Strukturfehler.ZU_LANG, 6, "IDE", 3, 1));
  }

  @Test
  void leeresKannElementIstKeinFehler() {
    assertThat(baum(ersetzt(GUELTIG, 10, "SEQ+Z79")).befunde()).isEmpty();
  }

  @Test
  void kennungDarfAuchInEinemSpaeterenElementStehen() {
    var struktur =
        new Migstruktur(
            "UTILMD",
            Optional.empty(),
            List.of(
                Ministruktur.segment("00001", "UNH", Migstatus.M, 1),
                Ministruktur.gruppe(
                    "SG10",
                    Migstatus.C,
                    9,
                    Ministruktur.segment("00090", "CCI+++ZB3", Migstatus.M, 1)),
                Ministruktur.gruppe(
                    "SG10",
                    Migstatus.C,
                    9,
                    Ministruktur.segment("00091", "CCI+Z66", Migstatus.M, 1))));

    var baum =
        new Strukturleser(struktur)
            .lies(Ministruktur.rohling("UNH+1+UTILMD:D:11A:UN:S2.2", "CCI+Z66", "CCI+++ZB3"));

    assertThat(baum.befunde()).isEmpty();
    assertThat(baum.wurzel().gruppen())
        .extracting(instanz -> instanz.ausloeser().definition().nr())
        .containsExactly("00091", "00090");
  }

  static String[] mit(String[] segmente, int vor, String... neu) {
    var liste = new ArrayList<>(List.of(segmente));
    liste.addAll(vor, List.of(neu));
    return liste.toArray(String[]::new);
  }

  static String[] ersetzt(String[] segmente, int stelle, String neu) {
    var kopie = segmente.clone();
    kopie[stelle] = neu;
    return kopie;
  }
}
