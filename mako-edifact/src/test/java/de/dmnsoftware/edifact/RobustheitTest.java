package de.dmnsoftware.edifact;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import de.dmnsoftware.edifact.EdifactArbitraries.Nachrichtenprobe;
import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.Size;
import org.junit.jupiter.api.Test;

class RobustheitTest {

  private static final String UNB =
      "UNB+UNOC:3+9910000000010:500+9920000000027:500+261123:0815+REF1'";

  record Eingriff(int art, double stelle, byte zeichen, int laenge) {}

  @Property(tries = 1000)
  void beliebigeBytes(@ForAll @Size(max = 300) byte[] bytes) {
    pruefe(bytes);
  }

  @Property(tries = 1000)
  void beliebigeSegmenteInBekanntenNachrichten(@ForAll("fachfremd") byte[] bytes) {
    pruefe(bytes);
  }

  @Property(tries = 1000)
  void verstuemmelteNachrichten(
      @ForAll("gueltig") byte[] gueltig, @ForAll("eingriffe") List<Eingriff> eingriffe) {
    pruefe(verstuemmle(gueltig, eingriffe));
  }

  @Test
  void unbAllein() {
    pruefe(UNB.getBytes(ISO_8859_1));
  }

  @Provide
  Arbitrary<byte[]> gueltig() {
    return Combinators.combine(
            EdifactArbitraries.trennzeichen(),
            EdifactArbitraries.interchangekopf(),
            EdifactArbitraries.nachricht().list().ofMinSize(1).ofMaxSize(2))
        .as(RobustheitTest::schreibe);
  }

  @Provide
  Arbitrary<byte[]> fachfremd() {
    var tag =
        Arbitraries.of(
            "BGM", "DTM", "NAD", "IDE", "LOC", "RFF", "STS", "UNS", "LIN", "PIA", "QTY", "ERC",
            "UCI", "UCM", "UCS", "UCD", "FTX");
    var komponente =
        Arbitraries.oneOf(
            Arbitraries.of(
                "",
                "137",
                "92",
                "93",
                "7",
                "E01",
                "Z16",
                "Z17",
                "Z13",
                "TN",
                "MS",
                "MR",
                "DP",
                "172",
                "163",
                "164",
                "303",
                "102",
                "5",
                "220",
                "ACE",
                "171",
                "AGO",
                "ACW",
                "4",
                "9910000000010",
                "293",
                "500",
                "51234567895",
                "55001",
                "D",
                "1,5",
                "-1.5",
                "x?"),
            EdifactArbitraries.text(6));
    var segment =
        Combinators.combine(
                tag,
                komponente
                    .list()
                    .ofMinSize(1)
                    .ofMaxSize(4)
                    .map(Datenelement::new)
                    .list()
                    .ofMaxSize(4))
            .as(Segment::new);
    var kennung =
        Arbitraries.of(
            Nachrichtenkennung.UTILMD,
            Nachrichtenkennung.MSCONS,
            Nachrichtenkennung.APERAK,
            Nachrichtenkennung.CONTRL);
    var probe =
        Combinators.combine(EdifactArbitraries.text(14), kennung, segment.list().ofMaxSize(25))
            .as((referenz, typ, segmente) ->
                new Nachrichtenprobe(new Nachrichtenkopf(referenz, typ), segmente));
    return Combinators.combine(
            EdifactArbitraries.trennzeichen(),
            EdifactArbitraries.interchangekopf(),
            probe.list().ofMinSize(1).ofMaxSize(2))
        .as((trennzeichen, kopf, proben) -> {
          var ausgabe = new ByteArrayOutputStream();
          try {
            var schreiber = new InterchangeSchreiber(ausgabe, trennzeichen, kopf);
            for (var nachricht : proben) {
              schreiber.nachricht(nachricht.kopf(), nachricht.segmente());
            }
            schreiber.abschliessen();
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
          return ausgabe.toByteArray();
        });
  }

  @Provide
  Arbitrary<List<Eingriff>> eingriffe() {
    var heikel = new ArrayList<Byte>();
    for (byte b : "'+:?. \r\n\u0000UNHTZ0123456789".getBytes(ISO_8859_1)) {
      heikel.add(b);
    }
    var zeichen = Arbitraries.oneOf(Arbitraries.of(heikel), Arbitraries.bytes());
    return Combinators.combine(
            Arbitraries.integers().between(0, 4),
            Arbitraries.doubles().between(0, 1),
            zeichen,
            Arbitraries.integers().between(1, 20))
        .as(Eingriff::new)
        .list()
        .ofMinSize(1)
        .ofMaxSize(4);
  }

  static byte[] verstuemmle(byte[] gueltig, List<Eingriff> eingriffe) {
    var bytes = new ArrayList<Byte>();
    for (byte b : gueltig) {
      bytes.add(b);
    }
    for (var eingriff : eingriffe) {
      int stelle = (int) (eingriff.stelle() * bytes.size());
      int ende = Math.min(bytes.size(), stelle + eingriff.laenge());
      switch (eingriff.art()) {
        case 0 -> {
          if (stelle < bytes.size()) {
            bytes.set(stelle, eingriff.zeichen());
          }
        }
        case 1 -> bytes.subList(stelle, ende).clear();
        case 2 -> bytes.add(stelle, eingriff.zeichen());
        case 3 -> bytes.subList(stelle, bytes.size()).clear();
        default -> bytes.addAll(stelle, new ArrayList<>(bytes.subList(stelle, ende)));
      }
    }
    var verstuemmelt = new byte[bytes.size()];
    for (int i = 0; i < verstuemmelt.length; i++) {
      verstuemmelt[i] = bytes.get(i);
    }
    return verstuemmelt;
  }

  static void pruefe(byte[] bytes) {
    assertTimeoutPreemptively(
        Duration.ofSeconds(5),
        () -> {
          var ausnahme = catchThrowable(() -> verarbeite(bytes));
          if (ausnahme != null) {
            assertThat(ausnahme).isInstanceOf(EdifactSyntaxFehler.class);
            assertThat(((EdifactSyntaxFehler) ausnahme).auszug()).hasSizeLessThanOrEqualTo(40);
            assertThat(ausnahme.getMessage()).doesNotContainPattern("[\\p{Cntrl}\\u0100-\\uFFFF]");
            assertThat(((EdifactSyntaxFehler) ausnahme).detail()).hasSizeLessThanOrEqualTo(120);
          }
        });
  }

  private static void verarbeite(byte[] bytes) {
    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var nachrichtenleser = new Nachrichtenleser(leser.trennzeichen());
    new Nachrichtensammler(leser).forEachRemaining(nachrichtenleser::lesen);
  }

  private static byte[] schreibe(
      Trennzeichen trennzeichen, Interchangekopf kopf, List<Nachricht> nachrichten) {
    var ausgabe = new ByteArrayOutputStream();
    try {
      var schreiber = new InterchangeSchreiber(ausgabe, trennzeichen, kopf);
      var nachrichtenschreiber = new Nachrichtenschreiber(trennzeichen);
      for (var nachricht : nachrichten) {
        schreiber.nachricht(nachricht.kopf(), nachrichtenschreiber.schreiben(nachricht));
      }
      schreiber.abschliessen();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ausgabe.toByteArray();
  }
}
