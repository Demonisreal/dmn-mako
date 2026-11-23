package de.dmnsoftware.edifact.syntax;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.EdifactArbitraries;
import de.dmnsoftware.edifact.EdifactArbitraries.Segmentstrom;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;

class SegmentEigenschaftenTest {

  @Property(tries = 500)
  void schreibenNachLesenErgibtDieselbenBytes(@ForAll("stroeme") Segmentstrom strom)
      throws IOException {
    var original = schreibe(strom.trennzeichen(), strom.segmente());

    var leser = new SegmentLeser(new ByteArrayInputStream(original));
    var neu = new ByteArrayOutputStream();
    var schreiber = new SegmentSchreiber(neu, leser.trennzeichen());
    while (leser.hasNext()) {
      schreiber.schreibe(leser.next().segment());
    }

    assertThat(neu.toByteArray()).isEqualTo(original);
    zaehleRandfaelle(strom);
  }

  @Property(tries = 500)
  void lesenNachSchreibenErgibtDieselbenSegmente(@ForAll("stroeme") Segmentstrom strom)
      throws IOException {
    var leser =
        new SegmentLeser(
            new ByteArrayInputStream(schreibe(strom.trennzeichen(), strom.segmente())));
    List<Segment> gelesen = new ArrayList<>();
    leser.forEachRemaining(g -> gelesen.add(g.segment()));

    assertThat(leser.trennzeichen()).isEqualTo(strom.trennzeichen());
    assertThat(gelesen).isEqualTo(strom.segmente());
  }

  @Property(tries = 300)
  void zeilenumbruecheNachDemSegmentendeAendernNichts(@ForAll("stroeme") Segmentstrom strom)
      throws IOException {
    var kanonisch = schreibe(strom.trennzeichen(), strom.segmente());
    var mitUmbruch = new ByteArrayOutputStream();
    var schreiber = new SegmentSchreiber(mitUmbruch, strom.trennzeichen());
    for (var segment : strom.segmente()) {
      schreiber.schreibe(segment);
      mitUmbruch.write(new byte[] {'\r', '\n'});
    }

    var leser = new SegmentLeser(new ByteArrayInputStream(mitUmbruch.toByteArray()));
    var neu = new ByteArrayOutputStream();
    var neuSchreiber = new SegmentSchreiber(neu, leser.trennzeichen());
    while (leser.hasNext()) {
      neuSchreiber.schreibe(leser.next().segment());
    }

    assertThat(neu.toByteArray()).isEqualTo(kanonisch);
  }

  private static void zaehleRandfaelle(Segmentstrom strom) {
    var t = strom.trennzeichen();
    var elemente =
        strom.segmente().stream().flatMap(segment -> segment.elemente().stream()).toList();
    var komponenten = elemente.stream().flatMap(element -> element.komponenten().stream()).toList();
    var randfaelle =
        Map.of(
            "leeres Element am Ende",
            strom.segmente().stream()
                .anyMatch(segment ->
                    !segment.elemente().isEmpty() && segment.elemente().getLast().istLeer()),
            "leeres Element in der Mitte",
            strom.segmente().stream()
                .anyMatch(segment ->
                    segment.elemente().stream()
                        .limit(Math.max(0, segment.elemente().size() - 1))
                        .anyMatch(Datenelement::istLeer)),
            "leere Komponente am Ende",
            elemente.stream()
                .anyMatch(element ->
                    element.komponenten().size() > 1 && element.komponenten().getLast().isEmpty()),
            "leere Komponente in der Mitte",
            elemente.stream()
                .anyMatch(element ->
                    element.komponenten().stream()
                        .limit(element.komponenten().size() - 1)
                        .anyMatch(String::isEmpty)),
            "Freigabezeichen am Komponentenende",
            komponenten.stream().anyMatch(k -> k.endsWith(String.valueOf(t.freigabe()))),
            "freigegebenes Segmentende",
            komponenten.stream().anyMatch(k -> k.indexOf(t.segmentende()) >= 0),
            "abweichendes UNA",
            t.unaVorhanden() && !t.equals(Trennzeichen.STANDARD.mitUna()),
            "Dezimalzeichen Komma",
            t.dezimal() == ',');
    randfaelle.forEach((randfall, getroffen) -> {
      Statistics.label(randfall).collect(getroffen);
      Statistics.label(randfall)
          .coverage(abdeckung -> abdeckung.check(true).percentage(p -> p > 5));
    });
  }

  @Provide
  Arbitrary<Segmentstrom> stroeme() {
    return EdifactArbitraries.segmentstrom();
  }

  static byte[] schreibe(Trennzeichen trennzeichen, List<Segment> segmente) throws IOException {
    var ausgabe = new ByteArrayOutputStream();
    var schreiber = new SegmentSchreiber(ausgabe, trennzeichen);
    for (var segment : segmente) {
      schreiber.schreibe(segment);
    }
    return ausgabe.toByteArray();
  }
}
