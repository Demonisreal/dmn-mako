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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MsconsTest {

  private static final MarktpartnerId MSB = new MarktpartnerId("9930000000034", Vergabestelle.BDEW);
  private static final String KOPF =
      "BGM+Z48+M1+9'DTM+137:202611230815?+00:303'RFF+Z13:13025'"
          + "NAD+MS+9930000000034::293'NAD+MR+9910000000010::293'UNS+D'";
  private static final String LASTGANG =
      KOPF
          + "NAD+DP'LOC+172+51234567895'DTM+163:202611222300?+00:303'DTM+164:202611222330?+00:303'"
          + "LIN+1'PIA+5+1-1?:1.29.0:SRW'"
          + "QTY+220:1.250:KWH'DTM+163:202611222300?+00:303'DTM+164:202611222315?+00:303'"
          + "QTY+67:-0.5'DTM+163:202611222315?+00:303'DTM+164:202611222330?+00:303'STS+Z32++Z88'";

  private final MsconsLeser leser = new MsconsLeser(Trennzeichen.STANDARD);

  @Test
  void liestLastgang() {
    var mscons = leser.lesen(Rohlinge.aus(Rohlinge.MSCONS, LASTGANG));

    assertThat(mscons)
        .isEqualTo(
            new Mscons(
                new Nachrichtenkopf("1", Nachrichtenkennung.MSCONS),
                "Z48",
                "M1",
                "9",
                Instant.parse("2026-11-23T08:15:00Z"),
                new Pruefidentifikator(13025),
                MSB,
                UtilmdTest.LIEFERANT,
                List.of(
                    new Mscons.Messreihe(
                        new MaloId("51234567895"),
                        Optional.of(
                            new Mscons.Messperiode(
                                Instant.parse("2026-11-22T23:00:00Z"),
                                Instant.parse("2026-11-22T23:30:00Z"))),
                        List.of(
                            new Mscons.Position(
                                1,
                                "1-1:1.29.0",
                                "SRW",
                                List.of(
                                    new Mscons.Messwert(
                                        Mscons.Messwertstatus.WAHRER_WERT,
                                        new BigDecimal("1.250"),
                                        Optional.of("KWH"),
                                        new Mscons.Messperiode(
                                            Instant.parse("2026-11-22T23:00:00Z"),
                                            Instant.parse("2026-11-22T23:15:00Z"))),
                                    new Mscons.Messwert(
                                        Mscons.Messwertstatus.ERSATZWERT,
                                        new BigDecimal("-0.5"),
                                        Optional.empty(),
                                        new Mscons.Messperiode(
                                            Instant.parse("2026-11-22T23:15:00Z"),
                                            Instant.parse("2026-11-22T23:30:00Z"))))))))));
  }

  @Test
  void liestZaehlerstandMitNutzungszeitpunkt() {
    var mscons =
        leser.lesen(
            Rohlinge.aus(
                Rohlinge.MSCONS,
                KOPF.replace("13025", "13017")
                    + "NAD+DP'LOC+172+DE0099200000271234500000000000042'"
                    + "LIN+1'PIA+5+1-1?:1.8.1:SRW'QTY+220:4711'DTM+7:202611222300?+00:303'"
                    + "DTM+9:20261122:102'"
                    + "LIN+2'PIA+5+1-1?:1.8.2:SRW'QTY+220:815'DTM+7:202611222300?+00:303'"));

    var reihe = mscons.messreihen().getFirst();
    assertThat(reihe.meldepunkt()).isEqualTo(new MeloId("DE0099200000271234500000000000042"));
    assertThat(reihe.uebertragungszeitraum()).isEmpty();
    assertThat(reihe.positionen())
        .extracting(Mscons.Position::positionsnummer)
        .containsExactly(1, 2);
    assertThat(reihe.positionen().getFirst().werte().getFirst().zeit())
        .isEqualTo(new Mscons.Nutzungszeitpunkt(Instant.parse("2026-11-22T23:00:00Z")));
  }

  @Test
  void dezimalzeichenAusDemUna() {
    var mscons =
        new MsconsLeser(Trennzeichen.ausUna(":+,? '"))
            .lesen(
                Rohlinge.aus(
                    "UNA:+,? '",
                    Rohlinge.MSCONS,
                    KOPF
                        + "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1:SRW'"
                        + "QTY+220:12,5'DTM+7:202611222300?+00:303'"));

    assertThat(mscons.messreihen().getFirst().positionen().getFirst().werte().getFirst().menge())
        .isEqualTo(new BigDecimal("12.5"));
  }

  @Test
  void falschesDezimalzeichen() {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class,
            () ->
                new MsconsLeser(Trennzeichen.ausUna(":+,? '"))
                    .lesen(
                        Rohlinge.aus(
                            "UNA:+,? '",
                            Rohlinge.MSCONS,
                            KOPF
                                + "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1:SRW'"
                                + "QTY+220:12.5'DTM+7:202611222300?+00:303'")));

    assertThat(fehler.grund()).isEqualTo(Grund.DEZIMALZEICHEN_FALSCH);
    assertThat(fehler.contrlCode()).isEqualTo(19);
    assertThat(fehler.segmentposition()).isEqualTo(12);
    assertThat(fehler.fundstelle().segmentnummer()).isEqualTo(13);
    assertThat(fehler.elementposition()).isEqualTo(2);
    assertThat(fehler.komponentenposition()).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "QTY+220:1e5'DTM+7:202611222300?+00:303'   | WERT_UNGUELTIG      | 12 | 2 | 2",
        "QTY+220:.5'DTM+7:202611222300?+00:303'    | WERT_UNGUELTIG      | 12 | 2 | 2",
        "QTY+220:1 000'DTM+7:202611222300?+00:303' | WERT_UNGUELTIG      | 12 | 2 | 2",
        "QTY+220:?+1'DTM+7:202611222300?+00:303'   | WERT_UNGUELTIG      | 12 | 2 | 2",
        "QTY+999:1'DTM+7:202611222300?+00:303'     | WERT_UNGUELTIG      | 12 | 2 | 1",
        "QTY+220:1'DTM+7:202602302300?+00:303'     | WERT_UNGUELTIG      | 13 | 2 | 2",
        "QTY+220:1'                                | PFLICHTANGABE_FEHLT | 12 | 0 | 0",
        "QTY+220:1'DTM+163:202611222300?+00:303'   | PFLICHTANGABE_FEHLT | 13 | 0 | 0",
        "QTY+220:1'DTM+164:202611222300?+00:303'   | PFLICHTANGABE_FEHLT | 13 | 0 | 0",
        "QTY+220'DTM+7:202611222300?+00:303'       | PFLICHTANGABE_FEHLT | 12 | 2 | 2"
      })
  void ungueltigeMengen(String segmente, Grund grund, int position, int element, int komponente) {
    var fehler =
        fehler(KOPF + "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1:SRW'" + segmente.strip());

    assertThat(fehler)
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @Test
  void zahlMitGenau35ZeichenIstErlaubt() {
    var mscons =
        leser.lesen(
            Rohlinge.aus(
                Rohlinge.MSCONS,
                KOPF
                    + "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1:SRW'QTY+220:"
                    + "1".repeat(31)
                    + ".125'DTM+7:202611222300?+00:303'"));

    assertThat(mscons.messreihen().getFirst().positionen().getFirst().werte().getFirst().menge())
        .isEqualByComparingTo("1".repeat(31) + ".125");
  }

  @Test
  void zahlMitMehrAls35Zeichen() {
    var fehler =
        fehler(
            KOPF
                + "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1:SRW'QTY+220:"
                + "1".repeat(32)
                + ".125'DTM+7:202611222300?+00:303'");

    assertThat(fehler.grund()).isEqualTo(Grund.WERT_UNGUELTIG);
    assertThat(fehler.detail()).contains("35");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "NAD+DP'LOC+172+4123'                               | WERT_UNGUELTIG       | 9  | 3 | 1",
        "NAD+DED'LOC+Z04+H0'                                | UNERWARTETES_SEGMENT | 8  | 1 | 1",
        "NAD+DP'LOC+107+X'                                  | UNERWARTETES_SEGMENT | 9  | 1 | 1",
        "NAD+DP'LOC+172+51234567895'LIN+X'                  | WERT_UNGUELTIG       | 10 | 2 | 1",
        "NAD+DP'LOC+172+51234567895'LIN+1234567'            | WERT_UNGUELTIG       | 10 | 2 | 1",
        "NAD+DP'LOC+172+51234567895'LIN+1'QTY+220:1'        | UNERWARTETES_SEGMENT | 11 | 1 | 1",
        "NAD+DP'LOC+172+51234567895'LIN+1'PIA+5+1-1?:1.8.1' | PFLICHTANGABE_FEHLT  | 11 | 3 | 2",
        "NAD+DP'                                            | PFLICHTANGABE_FEHLT  | 8  | 0 | 0"
      })
  void ungueltigeMessreihen(
      String segmente, Grund grund, int position, int element, int komponente) {
    assertThat(fehler(KOPF + segmente.strip()))
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "BGM+Z48+M1'DTM+137:202611230815?+00:303' | PFLICHTANGABE_FEHLT | 2 | 4 | 1",
        "BGM+Z48+M1+9'DTM+735:202611230815?+00:303'RFF+Z13:13025' | UNERWARTETES_SEGMENT | 3 | 1 | 1",
        "BGM+Z48+M1+9'RFF+Z13:13025'NAD+MS+9930000000034::293' | UNERWARTETES_SEGMENT | 3 | 1 | 1",
        "BGM+Z48+M1+9'DTM+137:202602310815?+00:303'RFF+Z13:13025' | WERT_UNGUELTIG | 3 | 2 | 2",
        "BGM+Z48+M1+9'DTM+137:202611232400?+00:303'RFF+Z13:13025' | WERT_UNGUELTIG | 3 | 2 | 2",
        "BGM+Z48+M1+9'DTM+137:202613231200?+00:303'RFF+Z13:13025' | WERT_UNGUELTIG | 3 | 2 | 2",
        "BGM+Z48+M1+9'DTM+137:202611230815?+00:303'NAD+MS+9930000000034::293' | PFLICHTANGABE_FEHLT | 4 | 0 | 0",
        "BGM+Z48+M1+9'DTM+137:202611230815?+00:303'RFF+Z13:13025'UNS+D' | PFLICHTANGABE_FEHLT | 4 | 0 | 0",
        "BGM+Z48+M1+9'DTM+137:202611230815?+00:303'RFF+Z13:13025'NAD+MS+9930000000034::293'UNS+D' | PFLICHTANGABE_FEHLT | 5 | 0 | 0",
        "BGM+Z48+M1+9'DTM+137:202611230815?+00:303'RFF+Z13:13025'NAD+MS+9930000000034::293'NAD+MR+9910000000010::293' | PFLICHTANGABE_FEHLT | 6 | 0 | 0"
      })
  void kopfUnvollstaendigOderFalsch(
      String segmente, Grund grund, int position, int element, int komponente) {
    assertThat(fehler(segmente.strip()))
        .extracting(
            EdifactSyntaxFehler::grund,
            EdifactSyntaxFehler::segmentposition,
            EdifactSyntaxFehler::elementposition,
            EdifactSyntaxFehler::komponentenposition)
        .containsExactly(grund, position, element, komponente);
  }

  @Test
  void schreibtUndLiestDasselbe() {
    var mscons = leser.lesen(Rohlinge.aus(Rohlinge.MSCONS, LASTGANG));
    var schreiber = new MsconsSchreiber(',');

    var segmente = schreiber.schreiben(mscons);

    assertThat(segmente)
        .extracting(segment -> segment.alsText(Trennzeichen.STANDARD))
        .contains("NAD+DP'", "QTY+220:1,250:KWH'", "QTY+67:-0,5'", "UNS+D'", "LIN+1'");
  }

  @Test
  void modellregeln() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Mscons.Position(-1, "1-1:1.8.1", "SRW", List.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Mscons.Position(1, "", "SRW", List.of()));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new Mscons.Messwert(
                Mscons.Messwertstatus.WAHRER_WERT,
                BigDecimal.ONE,
                Optional.of(""),
                new Mscons.Nutzungszeitpunkt(Instant.EPOCH)));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> messwert(new BigDecimal("1E+3")))
        .withMessageContaining("n..35");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> messwert(new BigDecimal("1E999999999")))
        .withMessageContaining("n..35");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> messwert(new BigDecimal("-" + "1".repeat(35))))
        .withMessageContaining("n..35");
    assertThat(messwert(new BigDecimal("-" + "1".repeat(34))).menge()).isNegative();
    assertThatIllegalArgumentException().isThrownBy(() -> Mscons.Messwertstatus.ausCode("99"));
    assertThat(Mscons.Messwertstatus.ausCode("Z18"))
        .isEqualTo(Mscons.Messwertstatus.VORLAEUFIGER_WERT);
  }

  private static Mscons.Messwert messwert(BigDecimal menge) {
    return new Mscons.Messwert(
        Mscons.Messwertstatus.WAHRER_WERT,
        menge,
        Optional.empty(),
        new Mscons.Nutzungszeitpunkt(Instant.EPOCH));
  }

  private EdifactSyntaxFehler fehler(String segmente) {
    var fehler =
        catchThrowableOfType(
            EdifactSyntaxFehler.class, () -> leser.lesen(Rohlinge.aus(Rohlinge.MSCONS, segmente)));
    assertThat(fehler).as("Fehler für %s", segmente).isNotNull();
    return fehler;
  }
}
