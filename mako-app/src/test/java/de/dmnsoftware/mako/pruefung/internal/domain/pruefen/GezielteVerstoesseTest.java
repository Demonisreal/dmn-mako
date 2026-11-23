package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.internal.adapter.regeln.Regelkopie;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturfehler;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pidangabe;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GezielteVerstoesseTest {

  @ParameterizedTest(name = "{0}: {3}")
  @CsvSource(
      delimiter = '|',
      value = {
        "55078 | DTM+92:202610312300?+00:303' | '' | PFLICHT_FEHLT | Beginn zum",
        "55078 | STS+7++E03+ZW0' | STS+7++E01+ZW0' | CODE_NICHT_ERLAUBT | Transaktionsgrund",
        "55078 | DTM+137:202610050915?+00:303' | DTM+137:202610050915?+01:303' | FORMAT | Nachrichtendatum",
        "55078 | LOC+Z16+51238696781' | LOC+Z16+51238696781'\\nLOC+Z16+51238696781' | WIEDERHOLUNG | Marktlokation",
        "55078 | STS+E01++A55:E_0623' | STS+E01++A55:E_0623'\\nSTS+E01++A55:E_0623' | WIEDERHOLUNG | Status der Antwort",
        "55078 | DTM+137:202610050915?+00:303' | DTM+137:202610051000?+00:303' | ZEIT_UNPLAUSIBEL | Nachrichtendatum",
        "55080 | RFF+TN:A55077' | '' | PFLICHT_FEHLT | Referenz Vorgangsnummer",
        "13017 | QTY+220:12345.6' | QTY+220:-5' | FORMAT | Menge",
        "13017 | +MK13017++VL' | +MK13017++TL' | CODE_NICHT_ERLAUBT | Nutzdaten-Kopfsegment",
        "13018 | DTM+164:202609302215?+00:303' | DTM+164:202609302200?+00:303' | ZEITINTERVALL_NEGATIV | DTM+163",
        "55005 | IDE+24+V55005' | IDE+24+V55005'\\nDTM+92:202612012300?+00:303' | ZEITINTERVALL_NEGATIV | DTM+92",
        "13018 | UNT+17+1' | QTY+220:1.5'\\nDTM+163:202609302215?+00:303'\\nDTM+164:202609302230?+00:303'\\nUNT+17+1' | ZEITREIHE_UNVOLLSTAENDIG | QTY+220",
        "55078 | STS+7++E03+ZW0' | STS+7++E03' | PFLICHT_FEHLT | Transaktionsgrund",
      })
  void gezielterVerstossErgibtGenauDiesenFehler(
      int pid, String alt, String neu, Verstossart art, String ort) {
    var verstoesse = verstoesse(nachricht(pid).replace(alt, neu.replace("\\n", "\n")));

    assertThat(verstoesse)
        .anySatisfy(verstoss -> {
          assertThat(verstoss.art()).isEqualTo(art);
          assertThat(verstoss.ort().bezeichnung()).startsWith(ort);
        });
  }

  @Test
  void fehlerImKopfGehoertZuKeinemVorgang() {
    var ergebnis =
        Pruefumgebung.pruefe(rohling(nachricht(55078).replace("BGM+E01+D55078'\n", "BGM+E01'\n")));

    assertThat(ergebnis.ahb().kopf().verstoesse())
        .singleElement()
        .satisfies(verstoss -> {
          assertThat(verstoss.art()).isEqualTo(Verstossart.PFLICHT_FEHLT);
          assertThat(verstoss.geschaeftsvorfall()).isZero();
        });
  }

  @Test
  void pidAusFremderRolleWirdNichtVerarbeitet() {
    var ergebnis =
        Pruefumgebung.pruefe(rohling(nachricht(55002).replace("RFF+Z13:55002", "RFF+Z13:55001")));

    assertThat(ergebnis.syntax().befunde()).isEmpty();
    assertThat(ergebnis.ahb().vorfaelle())
        .singleElement()
        .isInstanceOf(Vorfallergebnis.NichtVerarbeitet.class);
  }

  @Test
  void pidOhneSchabloneIstKlaerfall() {
    var ohneSchablone =
        Pruefumgebung.VERSION.pruefidentifikatoren().angaben().stream()
            .filter(angabe -> angabe.typ().equals("UTILMD"))
            .filter(Pidangabe::empfaengerLieferant)
            .filter(angabe -> !angabe.schablone())
            .findFirst()
            .orElseThrow();
    var ergebnis =
        Pruefumgebung.pruefe(
            rohling(
                nachricht(55002)
                    .replace("RFF+Z13:55002", "RFF+Z13:" + ohneSchablone.pid().alsText())));

    assertThat(ergebnis.ahb().vorfaelle())
        .singleElement()
        .isInstanceOf(Vorfallergebnis.OhneSchablone.class);
  }

  @Test
  void unbekannteUndFehlendePidSindSyntaxfehler() {
    var unbekannt =
        new Syntaxpruefer(Pruefumgebung.VERSION)
            .pruefe(rohling(nachricht(55002).replace("RFF+Z13:55002", "RFF+Z13:99999")));
    var fehlend =
        new Syntaxpruefer(Pruefumgebung.VERSION)
            .pruefe(rohling(nachricht(55002).replace("RFF+Z13:55002'\n", "")));

    assertThat(unbekannt.befunde())
        .extracting(befund -> befund.fehler())
        .contains(Strukturfehler.WERT_NICHT_ERLAUBT);
    assertThat(fehlend.befunde())
        .extracting(befund -> befund.fehler())
        .contains(Strukturfehler.SEGMENT_FEHLT);
  }

  @Test
  void paketUeberzogen(@TempDir Path wurzel) {
    var kopie =
        Regelkopie.von(wurzel, "2026-10-01")
            .ersetze(
                "MSCONS/13017.yaml",
                "kennung: \"STS+Z33\", name: \"Plausibilisierungshinweis\", status: [{s: \"soll\", wenn: \"([92] ⊻ [93]) ∧ [126]\"}]",
                "kennung: \"STS+Z33\", name: \"Plausibilisierungshinweis\", status: [{s: \"muss\", wenn: \"[93]\"}]");
    var version = Regelkopie.lade(List.of(kopie.wurzelmuster())).versionen().getFirst();
    var rohling =
        rohling(
            nachricht(13017)
                .replace(
                    "DTM+7:202609302200?+00:303'\n",
                    "DTM+7:202609302200?+00:303'\nSTS+Z33++Z84'\nSTS+Z33++Z85'\n"));
    var syntax = new Syntaxpruefer(version).pruefe(rohling);
    var ahb =
        new AhbPruefer(version, rohling.unb(), Pruefumgebung.JETZT, Trennzeichen.STANDARD)
            .pruefe("MSCONS", syntax);

    assertThat(syntax.befunde()).isEmpty();
    assertThat(((Vorfallergebnis.Geprueft) ahb.vorfaelle().getFirst()).befund().verstoesse())
        .extracting(Verstoss::art)
        .contains(Verstossart.PAKET_UEBERSCHRITTEN);
  }

  @Test
  void paketZaehltUeberDieWiederholungenDerGruppe(@TempDir Path wurzel) {
    var kopie =
        Regelkopie.von(wurzel, "2026-10-01")
            .ersetze(
                "MSCONS/13017.yaml",
                "{de: \"6063\", codes: [{c: \"220\", op: X},",
                "{de: \"6063\", codes: [{c: \"220\", op: X, wenn: \"[5P0..1]\"},");
    var version = Regelkopie.lade(List.of(kopie.wurzelmuster())).versionen().getFirst();
    var zweiWerte =
        nachricht(13017)
            .replace(
                "DTM+7:202609302200?+00:303'\n",
                "DTM+7:202609302200?+00:303'\nQTY+220:1.5'\nDTM+7:202609302215?+00:303'\n");

    assertThat(arten(version, zweiWerte)).contains(Verstossart.PAKET_UEBERSCHRITTEN);
    assertThat(arten(version, nachricht(13017))).doesNotContain(Verstossart.PAKET_UEBERSCHRITTEN);
  }

  @Test
  void paketIdOhneProduktpaketErgibtReferenzfehler() {
    var priorisierung =
        """
        UNB+UNOC:3+9900000000011:500+9900000000029:500+261005:0915+MK55077'
        UNH+1+UTILMD:D:11A:UN:S2.2'
        BGM+E01+D55077'
        DTM+137:202610050915?+00:303'
        NAD+MS+9900000000011::293'
        NAD+MR+9900000000029::293'
        IDE+24+V55077'
        DTM+92:202610312300?+00:303'
        STS+7++E03'
        LOC+Z16+51238696781'
        RFF+Z13:55077'
        SEQ+Z79+1'
        PIA+5+9991000002082:Z11'
        SEQ+ZH0+PAKET'
        UNT+15+1'
        UNZ+1+MK55077'
        """;

    assertThat(ausgehend(priorisierung.replace("SEQ+ZH0+PAKET", "SEQ+ZH0+2")))
        .anySatisfy(verstoss -> {
          assertThat(verstoss.art()).isEqualTo(Verstossart.REFERENZ_INTERN);
          assertThat(verstoss.bedingung()).contains(new BedingungsId(41));
        });
    assertThat(ausgehend(priorisierung.replace("SEQ+ZH0+PAKET", "SEQ+ZH0+1")))
        .noneSatisfy(verstoss -> assertThat(verstoss.art()).isEqualTo(Verstossart.REFERENZ_INTERN));
  }

  private static List<Verstoss> ausgehend(String text) {
    var rohling = rohling(text);
    var syntax = new Syntaxpruefer(Pruefumgebung.VERSION).pruefe(rohling);
    var ahb =
        new AhbPruefer(
                Pruefumgebung.VERSION, rohling.unb(), Pruefumgebung.JETZT, Trennzeichen.STANDARD)
            .pruefe("UTILMD", syntax, _ -> true, Pruefzeit.UNBEGRENZT);
    return ((Vorfallergebnis.Geprueft) ahb.vorfaelle().getFirst()).befund().verstoesse();
  }

  @Test
  void zeitintervallePaarenNurInDerselbenGruppe() {
    var zweiWerte =
        nachricht(13018)
            .replace(
                "UNT+17+1'",
                "QTY+220:1.5'\nDTM+163:202609302215?+00:303'\nDTM+164:ENDE'\nUNT+20+1'");

    assertThat(verstoesse(zweiWerte.replace("ENDE", "202609302230?+00:303")))
        .noneSatisfy(
            verstoss -> assertThat(verstoss.art()).isEqualTo(Verstossart.ZEITINTERVALL_NEGATIV));
    assertThat(verstoesse(zweiWerte.replace("ENDE", "202609302210?+00:303")))
        .filteredOn(verstoss -> verstoss.art() == Verstossart.ZEITINTERVALL_NEGATIV)
        .singleElement()
        .satisfies(verstoss ->
            assertThat(verstoss.ort().bezeichnung()).isEqualTo("DTM+163:202609302215?+00:303'"));
  }

  @Test
  void negativesZeitintervallZaehltNurImVorgangUndNichtImKopf() {
    var ergebnis =
        Pruefumgebung.pruefe(
            rohling(
                nachricht(55005)
                    .replace("IDE+24+V55005'", "IDE+24+V55005'\nDTM+92:202612012300?+00:303'")));

    assertThat(ergebnis.ahb().kopf().verstoesse()).isEmpty();
    assertThat(
            ((Vorfallergebnis.Geprueft) ergebnis.ahb().vorfaelle().getFirst())
                .befund()
                .verstoesse())
        .extracting(Verstoss::art)
        .containsExactly(Verstossart.ZEITINTERVALL_NEGATIV);
  }

  @Test
  void offeneBedingungenWerdenJeOrtEinmalVermerkt() {
    var ergebnis = Pruefumgebung.pruefe(Pruefumgebung.minimalnachricht(55078));
    var offen =
        ((Vorfallergebnis.Geprueft) ergebnis.ahb().vorfaelle().getFirst()).befund().nichtGeprueft();

    assertThat(offen)
        .isNotEmpty()
        .allSatisfy(eintrag -> {
          assertThat(eintrag.geschaeftsvorfall()).isEqualTo(1);
          assertThat(eintrag.bedingung()).isPresent();
          assertThat(eintrag.ort()).isNotBlank();
          assertThat(eintrag.grund())
              .matches("(nicht entscheidbar|ohne Prädikat), Prüfbarkeit (EXTERN|NEIN)");
        });
    assertThat(
            offen.stream()
                .map(eintrag -> eintrag.bedingung().orElseThrow().nummer() + "|" + eintrag.ort()))
        .doesNotHaveDuplicates();
  }

  @Test
  void paketGenauAnSeinenGrenzen(@TempDir Path wurzel) {
    var kopie =
        Regelkopie.von(wurzel, "2026-10-01")
            .ersetze(
                "MSCONS/13017.yaml",
                "{de: \"6063\", codes: [{c: \"220\", op: X},",
                "{de: \"6063\", codes: [{c: \"220\", op: X, wenn: \"[5P2..2]\"},");
    var version = Regelkopie.lade(List.of(kopie.wurzelmuster())).versionen().getFirst();
    var wert = "QTY+220:1.5'\nDTM+7:202609302215?+00:303'\n";
    var basis = nachricht(13017);

    assertThat(arten(version, basis)).contains(Verstossart.PFLICHT_FEHLT);
    assertThat(arten(version, basis.replace("UNT+", wert + "UNT+")))
        .doesNotContain(Verstossart.PFLICHT_FEHLT, Verstossart.PAKET_UEBERSCHRITTEN);
    assertThat(arten(version, basis.replace("UNT+", wert + wert + "UNT+")))
        .contains(Verstossart.PAKET_UEBERSCHRITTEN);
  }

  private static List<Verstossart> arten(Formatversion version, String text) {
    var rohling = rohling(text);
    var syntax = new Syntaxpruefer(version).pruefe(rohling);
    var ahb =
        new AhbPruefer(version, rohling.unb(), Pruefumgebung.JETZT, Trennzeichen.STANDARD)
            .pruefe("MSCONS", syntax);
    assertThat(syntax.befunde()).isEmpty();
    return ((Vorfallergebnis.Geprueft) ahb.vorfaelle().getFirst())
        .befund().verstoesse().stream().map(Verstoss::art).toList();
  }

  private static List<Verstoss> verstoesse(String text) {
    var ergebnis = Pruefumgebung.pruefe(rohling(text));
    assertThat(ergebnis.syntax().befunde()).as("Syntax").isEmpty();
    return Stream.concat(
            ergebnis.ahb().kopf().verstoesse().stream(),
            ergebnis.ahb().vorfaelle().stream()
                .filter(Vorfallergebnis.Geprueft.class::isInstance)
                .flatMap(
                    vorfall -> ((Vorfallergebnis.Geprueft) vorfall).befund().verstoesse().stream()))
        .toList();
  }

  private static String nachricht(int pid) {
    try (var datei =
        GezielteVerstoesseTest.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi")) {
      return new String(datei.readAllBytes(), StandardCharsets.ISO_8859_1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Nachrichtenrohling rohling(String text) {
    var zeilen = Arrays.stream(text.split("\n")).filter(zeile -> !zeile.isBlank()).toList();
    int unh =
        zeilen.indexOf(
            zeilen.stream().filter(zeile -> zeile.startsWith("UNH+")).findFirst().orElseThrow());
    int unt =
        zeilen.indexOf(
            zeilen.stream().filter(zeile -> zeile.startsWith("UNT+")).findFirst().orElseThrow());
    var gezaehlt =
        zeilen.stream()
            .map(zeile -> zeile.startsWith("UNT+") ? "UNT+" + (unt - unh + 1) + "+1'" : zeile)
            .collect(Collectors.joining("\n", "", "\n"));
    return Pruefumgebung.rohling(gezaehlt.getBytes(StandardCharsets.ISO_8859_1));
  }
}
