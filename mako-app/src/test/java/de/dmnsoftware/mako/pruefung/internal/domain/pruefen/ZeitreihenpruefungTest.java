package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Stromtag;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ZeitreihenpruefungTest {

  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);
  private static final DateTimeFormatter DTM =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(ZoneOffset.UTC);
  private static final Stromtag KURZ = new Stromtag(LocalDate.of(2026, 3, 29));
  private static final Stromtag LANG = new Stromtag(LocalDate.of(2025, 10, 26));

  private record Periode(Instant beginn, Instant ende) {}

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"2026-03-29", "2026-09-30", "2025-10-26"})
  void vollstaendigerTagIstOhneBefundAuchMitZeitumstellung(LocalDate datum) {
    var tag = new Stromtag(datum);

    assertThat(zeitreihenbefunde(13018, tag, List.of(viertelstunden(tag, 0, tag.viertelstunden()))))
        .isEmpty();
  }

  @Test
  void reihenfolgeDerWerteSpieltKeineRolle() {
    var rueckwaerts = new ArrayList<>(viertelstunden(LANG, 0, 100));
    Collections.reverse(rueckwaerts);

    assertThat(zeitreihenbefunde(13018, LANG, List.of(rueckwaerts))).isEmpty();
  }

  @Test
  void tagMit100ViertelstundenIstMit96WertenUnvollstaendig() {
    assertThat(LANG.viertelstunden()).isEqualTo(100);

    assertThat(zeitreihenbefunde(13025, LANG, List.of(viertelstunden(LANG, 0, 96))))
        .singleElement()
        .satisfies(ort -> {
          assertThat(ort.bezeichnung()).isEqualTo("LIN+1'");
          assertThat(ort.original())
              .contains("Lücke 2025-10-26T22:00:00Z bis 2025-10-26T23:00:00Z");
        });
  }

  @Test
  void tagMit92ViertelstundenMitWertenFuer96UeberschreitetDenZeitraum() {
    assertThat(KURZ.viertelstunden()).isEqualTo(92);

    assertThat(zeitreihenbefunde(13018, KURZ, List.of(viertelstunden(KURZ, 0, 96))))
        .singleElement()
        .satisfies(ort -> {
          assertThat(ort.bezeichnung()).isEqualTo("QTY+220:1.5'");
          assertThat(ort.original()).contains("2026-03-29T22:00:00Z bis 2026-03-29T22:15:00Z");
        });
  }

  @Test
  void lueckeMittenImTagWirdMitIhrerLageGemeldet() {
    var perioden = new ArrayList<Periode>();
    perioden.addAll(viertelstunden(LANG, 0, 40));
    perioden.addAll(viertelstunden(LANG, 42, 100));

    assertThat(zeitreihenbefunde(13018, LANG, List.of(perioden)))
        .singleElement()
        .satisfies(ort ->
            assertThat(ort.original())
                .contains("Lücke 2025-10-26T08:00:00Z bis 2025-10-26T08:30:00Z"));
  }

  @Test
  void doppelteViertelstundeUeberschneidetSich() {
    var perioden = new ArrayList<>(viertelstunden(LANG, 0, 100));
    perioden.add(perioden.get(50));

    assertThat(zeitreihenbefunde(13018, LANG, List.of(perioden)))
        .singleElement()
        .satisfies(ort -> assertThat(ort.original().orElseThrow()).startsWith("überschneidet"));
  }

  @Test
  void wertAusserhalbDesRastersWirdGemeldet() {
    var perioden = new ArrayList<>(viertelstunden(LANG, 0, 100));
    var halbeStunde = new Periode(perioden.get(10).beginn(), perioden.get(11).ende());
    perioden.set(10, halbeStunde);
    perioden.remove(11);
    var verschoben = new ArrayList<>(viertelstunden(LANG, 0, 100));
    verschoben.set(
        20,
        new Periode(
            verschoben.get(20).beginn().plusSeconds(300),
            verschoben.get(20).ende().plusSeconds(300)));

    assertThat(zeitreihenbefunde(13018, LANG, List.of(perioden)))
        .singleElement()
        .satisfies(ort ->
            assertThat(ort.original()).contains("2025-10-26T00:30:00Z bis 2025-10-26T01:00:00Z"));
    assertThat(zeitreihenbefunde(13018, LANG, List.of(verschoben)))
        .extracting(Fehlerort::bezeichnung)
        .containsExactly("LIN+1'", "QTY+220:1.5'", "QTY+220:1.5'");
  }

  @Test
  void jedeKennzahlMussDenZeitraumFuerSichAbdecken() {
    var vollstaendig = viertelstunden(LANG, 0, 100);
    var unvollstaendig = viertelstunden(LANG, 0, 99);

    assertThat(zeitreihenbefunde(13018, LANG, List.of(vollstaendig, unvollstaendig)))
        .singleElement()
        .extracting(Fehlerort::bezeichnung)
        .isEqualTo("LIN+2'");
  }

  @Test
  void energiemengeOhneUebertragungszeitraumWirdNichtGeprueft() {
    assertThat(zeitreihenbefunde(13019, LANG, List.of(viertelstunden(LANG, 0, 3)))).isEmpty();
  }

  @Test
  void nichtAuswertbareZeitPrueftNichts() {
    var text =
        nachricht(13018, LANG, List.of(viertelstunden(LANG, 0, 4)))
            .replace(
                "DTM+164:" + DTM.format(LANG.ende()) + "?+00:303'",
                "DTM+164:202513262300?+00:303'");
    var ergebnis =
        Pruefumgebung.pruefe(Pruefumgebung.rohling(text.getBytes(StandardCharsets.ISO_8859_1)));

    assertThat(ergebnis.ahb().vorfaelle())
        .flatExtracting(vorfall -> ((Vorfallergebnis.Geprueft) vorfall).befund().verstoesse())
        .extracting(Verstoss::art)
        .doesNotContain(Verstossart.ZEITREIHE_UNVOLLSTAENDIG);
  }

  @Test
  void negativesIntervallBleibtZ34UndWirdNichtZusaetzlichZ30() {
    var perioden = new ArrayList<>(viertelstunden(LANG, 0, 100));
    perioden.add(new Periode(perioden.get(5).ende(), perioden.get(5).beginn()));

    assertThat(alleVerstoesse(nachricht(13018, LANG, List.of(perioden))))
        .extracting(Verstoss::art)
        .containsExactly(Verstossart.ZEITINTERVALL_NEGATIV);
  }

  private static List<Fehlerort> zeitreihenbefunde(
      int pid, Stromtag tag, List<List<Periode>> kennzahlen) {
    return befunde(nachricht(pid, tag, kennzahlen));
  }

  private static List<Fehlerort> befunde(String text) {
    return alleVerstoesse(text).stream()
        .filter(verstoss -> verstoss.art() == Verstossart.ZEITREIHE_UNVOLLSTAENDIG)
        .map(Verstoss::ort)
        .toList();
  }

  private static List<Verstoss> alleVerstoesse(String text) {
    var ergebnis =
        Pruefumgebung.pruefe(Pruefumgebung.rohling(text.getBytes(StandardCharsets.ISO_8859_1)));
    assertThat(ergebnis.syntax().befunde()).as("Syntax").isEmpty();
    return ergebnis.ahb().vorfaelle().stream()
        .filter(Vorfallergebnis.Geprueft.class::isInstance)
        .flatMap(vorfall -> ((Vorfallergebnis.Geprueft) vorfall).befund().verstoesse().stream())
        .toList();
  }

  private static List<Periode> viertelstunden(Stromtag tag, int von, int bis) {
    var perioden = new ArrayList<Periode>();
    for (int i = von; i < bis; i++) {
      var beginn = tag.beginn().plus(VIERTELSTUNDE.multipliedBy(i));
      perioden.add(new Periode(beginn, beginn.plus(VIERTELSTUNDE)));
    }
    return perioden;
  }

  private static String nachricht(int pid, Stromtag tag, List<List<Periode>> kennzahlen) {
    var segmente = new ArrayList<String>();
    segmente.add("UNH+1+MSCONS:D:04B:UN:2.5'");
    segmente.add("BGM+" + (pid == 13025 ? "Z48" : "7") + "+D" + pid + "+9'");
    segmente.add("DTM+137:202610050915?+00:303'");
    segmente.add("RFF+Z13:" + pid + "'");
    segmente.add("NAD+MS+9900000000037::293'");
    segmente.add("NAD+MR+9900000000011::293'");
    segmente.add("UNS+D'");
    segmente.add("NAD+DP'");
    segmente.add(
        pid == 13018 ? "LOC+172+DE0000000000000000000000000000001'" : "LOC+172+51238696781'");
    if (pid != 13019) {
      segmente.add(dtm("163", tag.beginn()));
      segmente.add(dtm("164", tag.ende()));
    } else {
      segmente.add("RFF+AGK:K1'");
    }
    for (int i = 0; i < kennzahlen.size(); i++) {
      segmente.add("LIN+" + (i + 1) + "'");
      segmente.add("PIA+5+1-1?:" + (i == 0 ? "1" : "2") + ".29.0:SRW'");
      for (var periode : kennzahlen.get(i)) {
        segmente.add("QTY+220:1.5'");
        segmente.add(dtm("163", periode.beginn()));
        segmente.add(dtm("164", periode.ende()));
      }
    }
    segmente.add("UNT+" + (segmente.size() + 1) + "+1'");
    return "UNB+UNOC:3+9900000000037:500+9900000000011:500+261005:0915+MK"
        + pid
        + "++"
        + (pid == 13019 ? "EM" : "TL")
        + "'\n"
        + String.join("\n", segmente)
        + "\nUNZ+1+MK"
        + pid
        + "'\n";
  }

  private static String dtm(String qualifier, Instant zeitpunkt) {
    return "DTM+" + qualifier + ":" + DTM.format(zeitpunkt) + "?+00:303'";
  }
}
