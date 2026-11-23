package de.dmnsoftware.edifact.testdaten;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class EingangsnachrichtenTest {

  private static final Instant SOMMER = Instant.parse("2027-06-14T09:41:00Z");
  private static final Instant WINTER = Instant.parse("2026-11-23T08:15:00Z");
  private static final DateTimeFormatter DTM_303 =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(ZoneOffset.UTC);

  static Stream<Arguments> jedePidMitMehrerenSaaten() {
    return Eingangsnachrichten.PRUEFIDENTIFIKATOREN.stream()
        .flatMap(pid ->
            LongStream.range(1, 9)
                .mapToObj(saat -> Arguments.of(pid, saat, saat % 2 == 0 ? SOMMER : WINTER)));
  }

  @ParameterizedTest
  @MethodSource("jedePidMitMehrerenSaaten")
  void gueltigeNachrichtLaesstSichAlsInterchangeLesen(int pid, long saat, Instant jetzt) {
    var kennungen = new Testkennungen(saat);
    var absender = kennungen.codenummer();
    var empfaenger = kennungen.codenummer();
    var nachricht = new Eingangsnachrichten(kennungen, jetzt).gueltig(pid, absender, empfaenger);

    var rohling =
        einziger(new Testinterchange(kennungen, jetzt).bytes(absender, empfaenger, nachricht));

    assertThat(rohling.kopf()).isEqualTo(nachricht.kopf());
    assertThat(rohling.segmente().stream().map(GelesenesSegment::segment))
        .containsExactlyElementsOf(nachricht.segmente());
    var typisiert = new Nachrichtenleser(Trennzeichen.STANDARD).lesen(rohling);
    var gelesen =
        switch (typisiert) {
          case Utilmd utilmd -> utilmd.vorgaenge().getFirst().pruefidentifikator();
          case Mscons mscons -> mscons.pruefidentifikator();
          default -> throw new AssertionError(typisiert);
        };
    assertThat(gelesen).isEqualTo(new Pruefidentifikator(pid));
  }

  @ParameterizedTest
  @MethodSource("jedePidMitMehrerenSaaten")
  void zeitangabenSindUtcUndTagesgrenzenInDeutscherZeit(int pid, long saat, Instant jetzt) {
    var kennungen = new Testkennungen(saat);
    var nachricht =
        new Eingangsnachrichten(kennungen, jetzt)
            .gueltig(pid, kennungen.codenummer(), kennungen.codenummer());

    var dtm303 =
        nachricht.segmente().stream()
            .filter(segment -> segment.tag().equals("DTM"))
            .filter(segment -> segment.komponente(0, 2).equals("303"))
            .toList();

    assertThat(dtm303).isNotEmpty();
    for (var dtm : dtm303) {
      var wert = dtm.komponente(0, 1);
      assertThat(wert).hasSize(15).endsWith("+00");
      var zeitpunkt = DTM_303.parse(wert.substring(0, 12), Instant::from);
      if (dtm.qualifier().equals("137")) {
        assertThat(zeitpunkt).isBeforeOrEqualTo(jetzt);
      } else if (!dtm.qualifier().equals("Z08")) {
        assertThat(tagesgrenzeOderViertelstunde(pid, zeitpunkt)).as("%s in %s", wert, pid).isTrue();
      }
      if (pid < 20000) {
        assertThat(zeitpunkt).isBeforeOrEqualTo(jetzt);
      }
    }
  }

  @ParameterizedTest
  @MethodSource("jedePidMitMehrerenSaaten")
  void pruefidentifikatorStehtGenauEinmalDrin(int pid, long saat, Instant jetzt) {
    var kennungen = new Testkennungen(saat);
    var nachricht =
        new Eingangsnachrichten(kennungen, jetzt)
            .gueltig(pid, kennungen.codenummer(), kennungen.codenummer());

    assertThat(nachricht.segmente())
        .filteredOn(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"))
        .extracting(segment -> segment.komponente(0, 1))
        .containsExactly(Integer.toString(pid));
  }

  @Test
  void gleicheSaatErgibtGleicheNachricht() {
    var erste = new Testkennungen(7);
    var zweite = new Testkennungen(7);

    assertThat(
            new Eingangsnachrichten(erste, WINTER)
                .gueltig(55002, erste.codenummer(), erste.codenummer()))
        .isEqualTo(
            new Eingangsnachrichten(zweite, WINTER)
                .gueltig(55002, zweite.codenummer(), zweite.codenummer()));
  }

  @Test
  void unbekannterPruefidentifikator() {
    var kennungen = new Testkennungen(1);

    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Eingangsnachrichten(kennungen, WINTER)
                .gueltig(55001, kennungen.codenummer(), kennungen.codenummer()))
        .withMessageContaining("55001");
  }

  @ParameterizedTest
  @CsvSource({"13017, VL", "13018, TL", "13019, EM", "13025, TL"})
  void anwendungsreferenzFolgtDemPruefidentifikator(int pid, String anwendungsreferenz) {
    var kennungen = new Testkennungen(3);
    var absender = kennungen.codenummer();
    var empfaenger = kennungen.codenummer();
    var nachricht = new Eingangsnachrichten(kennungen, WINTER).gueltig(pid, absender, empfaenger);

    var bytes = new Testinterchange(kennungen, WINTER).bytes(absender, empfaenger, nachricht);

    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      assertThat(leser.kopf().anwendungsreferenz()).contains(anwendungsreferenz);
    }
  }

  @Test
  void utilmdOhneAnwendungsreferenz() {
    var kennungen = new Testkennungen(3);
    var absender = kennungen.codenummer();
    var empfaenger = kennungen.codenummer();
    var nachricht = new Eingangsnachrichten(kennungen, WINTER).gueltig(55002, absender, empfaenger);

    var bytes = new Testinterchange(kennungen, WINTER).bytes(absender, empfaenger, nachricht);

    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      assertThat(leser.kopf().anwendungsreferenz()).isEmpty();
    }
  }

  @Test
  void segmentbauLiestSegmenteInDerStandardschreibweise() {
    var segmente =
        new Segmentbau()
            .segment("STS+7++E03+ZW4")
            .segment("FTX+ACB+++Text mit ?+ und ?:")
            .dtm("154", LocalDate.of(2026, 10, 20))
            .dtm("92", Instant.parse("2026-10-31T23:00:00Z"))
            .segmente();

    assertThat(segmente)
        .containsExactly(
            new Segment(
                "STS",
                Datenelement.of("7"),
                Datenelement.LEER,
                Datenelement.of("E03"),
                Datenelement.of("ZW4")),
            new Segment(
                "FTX",
                Datenelement.of("ACB"),
                Datenelement.LEER,
                Datenelement.LEER,
                Datenelement.of("Text mit + und :")),
            new Segment("DTM", Datenelement.of("154", "20261020", "102")),
            new Segment("DTM", Datenelement.of("92", "202610312300+00", "303")));
  }

  @Test
  void segmentbauNimmtGenauEinSegment() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Segmentbau().segment("BGM+E01+D1'DTM+137"));
  }

  private static boolean tagesgrenzeOderViertelstunde(int pid, Instant zeitpunkt) {
    var deutsch = zeitpunkt.atZone(ZoneId.of("Europe/Berlin"));
    if (pid == 13018 || pid == 13025) {
      return deutsch.getMinute() % 15 == 0;
    }
    return deutsch.toLocalTime().equals(LocalTime.MIDNIGHT);
  }

  private static Nachrichtenrohling einziger(byte[] bytes) {
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var sammler = new Nachrichtensammler(leser);
      var rohling = sammler.next();
      assertThat(sammler.hasNext()).isFalse();
      return rohling;
    }
  }
}
