package de.dmnsoftware.edifact.nachricht;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UtilmdTest {

  static final MarktpartnerId LIEFERANT = new MarktpartnerId("9910000000010", Vergabestelle.BDEW);
  static final MarktpartnerId NETZBETREIBER =
      new MarktpartnerId("9920000000027", Vergabestelle.BDEW);
  static final MaloId MALO = new MaloId("51234567895");
  static final MeloId MELO = new MeloId("DE0099200000271234500000000000042");

  private static final String KOPF =
      "BGM+E01+DOK1'DTM+137:202611230815?+00:303'"
          + "NAD+MS+9910000000010::293'NAD+MR+9920000000027::293'";
  private static final String ANMELDUNG =
      KOPF
          + "IDE+24+V1'DTM+92:202612312300?+00:303'STS+7++E03'"
          + "LOC+Z16+51234567895'LOC+Z17+DE0099200000271234500000000000042'RFF+Z13:55001'";

  private final UtilmdLeser leser = new UtilmdLeser(Trennzeichen.STANDARD);
  private final UtilmdSchreiber schreiber = new UtilmdSchreiber();

  @Test
  void liestAnmeldung() {
    var utilmd = leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, ANMELDUNG));

    assertThat(utilmd)
        .isEqualTo(
            new Utilmd(
                new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
                "E01",
                "DOK1",
                Instant.parse("2026-11-23T08:15:00Z"),
                LIEFERANT,
                NETZBETREIBER,
                List.of(
                    new Utilmd.Vorgang(
                        "V1",
                        new Pruefidentifikator(55001),
                        Optional.of(Instant.parse("2026-12-31T23:00:00Z")),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new Utilmd.Transaktionsgrund("E03", Optional.empty())),
                        List.of(),
                        Optional.empty(),
                        List.of(MALO),
                        List.of(MELO),
                        Optional.empty(),
                        List.of(),
                        List.of()))));
  }

  @Test
  void liestAntwortMitStatusUndBezug() {
    var utilmd =
        leser.lesen(
            Rohlinge.aus(
                Rohlinge.UTILMD,
                KOPF.replace("E01+DOK1", "E01+DOK2")
                    + "IDE+24+A1'DTM+92:202612312300?+00:303'STS+E01++A01:E_0624'"
                    + "LOC+Z16+51234567895'RFF+Z13:55003'RFF+TN:V1'"
                    + "IDE+24+A2'DTM+93:202701312300?+00:303'STS+E01++A02:E_0624'STS+E01++A03:E_0624'"
                    + "RFF+Z13:55002'"));

    assertThat(utilmd.vorgaenge()).hasSize(2);
    var ablehnung = utilmd.vorgaenge().getFirst();
    assertThat(ablehnung.antworten()).containsExactly(new Utilmd.Antwortstatus("A01", "E_0624"));
    assertThat(ablehnung.bezugsvorgang()).contains("V1");
    var zweiter = utilmd.vorgaenge().get(1);
    assertThat(zweiter.ende()).contains(Instant.parse("2027-01-31T23:00:00Z"));
    assertThat(zweiter.antworten()).hasSize(2);
  }

  @Test
  void nichtAbgebildeteSegmenteWerdenUebergangen() {
    var utilmd =
        leser.lesen(
            Rohlinge.aus(
                Rohlinge.UTILMD,
                "BGM+E01+DOK1'DTM+137:202611230815?+00:303'RFF+Z13:55065'"
                    + "NAD+MS+9910000000010::293'NAD+MR+9920000000027::293'"
                    + "IDE+Z01+LISTE'LOC+Z15+X'RFF+Z13:55065'"
                    + "IDE+24+V1'FTX+ACB+++Hinweis'RFF+Z13:55001'SEQ+Z01'RFF+Z18:51234567895'"));

    assertThat(utilmd.vorgaenge())
        .singleElement()
        .extracting(Utilmd.Vorgang::vorgangsnummer)
        .isEqualTo("V1");
  }

  @Test
  void schreibtInMigReihenfolgeOhneLeereEnden() {
    var utilmd = leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, ANMELDUNG));

    assertThat(schreiber.schreiben(utilmd))
        .extracting(segment -> segment.alsText(Trennzeichen.STANDARD))
        .containsExactly(
            "BGM+E01+DOK1'",
            "DTM+137:202611230815?+00:303'",
            "NAD+MS+9910000000010::293'",
            "NAD+MR+9920000000027::293'",
            "IDE+24+V1'",
            "DTM+92:202612312300?+00:303'",
            "STS+7++E03'",
            "LOC+Z16+51234567895'",
            "LOC+Z17+DE0099200000271234500000000000042'",
            "RFF+Z13:55001'");
  }

  @Test
  void vorgangOhnePruefidentifikator() {
    var fehler = fehler(KOPF + "IDE+24+V1'DTM+92:202612312300?+00:303'LOC+Z16+51234567895'");

    assertThat(fehler.grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(fehler.detail()).contains("RFF+Z13");
    assertThat(fehler.nachrichtenreferenz()).contains("1");
    assertThat(fehler.segmentposition()).isEqualTo(8);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "LOC+Z16+51234567894'RFF+Z13:55001' | 7 | 3 | 1",
        "LOC+Z17+AT0099200000271234500000000000042'RFF+Z13:55001' | 7 | 3 | 1",
        "RFF+Z13:5500'                       | 7 | 2 | 2",
        "DTM+92:202613312300?+00:303'RFF+Z13:55001' | 7 | 2 | 2",
        "DTM+92:202612312300:102'RFF+Z13:55001' | 7 | 2 | 3",
        "DTM+92:2026123123?+00:303'RFF+Z13:55001' | 7 | 2 | 2",
        "DTM+92:202602312300?+00:303'RFF+Z13:55001' | 7 | 2 | 2",
        "DTM+92:202612312400?+00:303'RFF+Z13:55001' | 7 | 2 | 2"
      })
  void ungueltigeWerteImVorgang(String segmente, int position, int element, int komponente) {
    var fehler = fehler(KOPF + "IDE+24+V1'" + segmente.strip());

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.segmentposition()).isEqualTo(position);
    assertThat(fehler.elementposition()).isEqualTo(element);
    assertThat(fehler.komponentenposition()).isEqualTo(komponente);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "DTM+137:202611230815?+00:303'NAD+MS+9910000000010::293' | erwartet BGM | 2 | 1 | 1",
        "BGM+E01+DOK1'NAD+MS+9910000000010::293' | erwartet DTM+137 | 3 | 1 | 1",
        "BGM+E01+DOK1'DTM+137:202611230815?+00:303'NAD+MR+9920000000027::293' | NAD+MS fehlt | 4 | 0 | 0",
        "BGM+E01+DOK1'DTM+137:202611230815?+00:303'NAD+MS+9910000000010::293' | NAD+MR fehlt | 4 | 0 | 0"
      })
  void kopfUnvollstaendig(
      String segmente, String detail, int position, int element, int komponente) {
    assertThat(fehler(segmente.strip()))
        .extracting(
            EdifactSyntaxFehler::detail,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(detail, position, element, komponente);
  }

  @Test
  void fehlerTraegtUnbUndNachrichtenkennung() {
    var fehler = fehler(KOPF + "IDE+24+V1'LOC+Z16+51234567894'RFF+Z13:55001'");

    assertThat(fehler.unb()).hasValueSatisfying(unb -> assertThat(unb.tag()).isEqualTo("UNB"));
    assertThat(fehler.nachrichtenkennung()).contains(Nachrichtenkennung.UTILMD.alsDatenelement());
    assertThat(fehler.ebene()).isEqualTo(EdifactSyntaxFehler.Ebene.UCD);
    assertThat(fehler.detail()).doesNotContain("51234567894");
    assertThat(fehler.getMessage()).doesNotContain("51234567894");
  }

  @Test
  void leereNachricht() {
    var fehler = fehler("");

    assertThat(fehler.grund()).isEqualTo(Grund.PFLICHTANGABE_FEHLT);
    assertThat(fehler.detail()).isEqualTo("BGM fehlt");
    assertThat(fehler.segmentposition()).isEqualTo(1);
  }

  @Test
  void marktpartnerMitFalscherVergabestelle() {
    var fehler = fehler("BGM+E01+DOK1'DTM+137:202611230815?+00:303'NAD+MS+9910000000010::500'");

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.elementposition()).isEqualTo(3);
    assertThat(fehler.komponentenposition()).isEqualTo(3);
  }

  @Test
  void modellregeln() {
    var kopf = new Nachrichtenkopf("1", Nachrichtenkennung.MSCONS);
    var datum = Instant.parse("2026-11-23T08:15:00Z");

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Utilmd(kopf, "E01", "D", datum, LIEFERANT, NETZBETREIBER, List.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Utilmd(
                new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
                "",
                "D",
                datum,
                LIEFERANT,
                NETZBETREIBER,
                List.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Utilmd.Vorgang(
                "",
                new Pruefidentifikator(55001),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                List.of(),
                List.of(),
                Optional.empty(),
                List.of(),
                List.of()));
    assertThatIllegalArgumentException().isThrownBy(() -> new Utilmd.Antwortstatus("A01", ""));
  }

  @Test
  void zeitpunktMitSekundenLaesstSichNichtSchreiben() {
    var utilmd =
        new Utilmd(
            new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
            "E01",
            "D",
            Instant.parse("2026-11-23T08:15:30Z"),
            LIEFERANT,
            NETZBETREIBER,
            List.of());

    assertThatIllegalArgumentException().isThrownBy(() -> schreiber.schreiben(utilmd));
  }

  private EdifactSyntaxFehler fehler(String segmente) {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class, () -> leser.lesen(Rohlinge.aus(Rohlinge.UTILMD, segmente)));
    assertThat(fehler).as("Fehler für %s", segmente).isNotNull();
    return fehler;
  }
}
