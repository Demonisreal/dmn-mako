package de.dmnsoftware.edifact.testdaten;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Ablehnung;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Anlass;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Messung;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Vorgangskopf;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PartnernachrichtenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:42Z");
  private static final Instant BEGINN = Instant.parse("2026-12-31T23:00:00Z");

  private static final Testkennungen KENNUNGEN = new Testkennungen(4711);
  private static final MarktpartnerId NETZBETREIBER = KENNUNGEN.codenummer();
  private static final MarktpartnerId LIEFERANT = KENNUNGEN.codenummer();
  private static final MarktpartnerId ALTLIEFERANT = KENNUNGEN.codenummer();
  private static final MaloId MALO = KENNUNGEN.malo();
  private static final Vorgangskopf KOPF = new Vorgangskopf(NETZBETREIBER, LIEFERANT, "B1");

  private final Partnernachrichten partner = new Partnernachrichten(JETZT);

  @ParameterizedTest
  @EnumSource(Anlass.class)
  void anmeldebestaetigung(Anlass anlass) {
    var vorgang = vorgang(partner.anmeldebestaetigung(KOPF, "V7", MALO, BEGINN, anlass), 55002);

    assertThat(vorgang.vorgangsnummer()).isEqualTo("B1");
    assertThat(vorgang.bezugsvorgang()).contains("V7");
    assertThat(vorgang.marktlokationen()).containsExactly(MALO);
    assertThat(vorgang.beginn()).contains(BEGINN);
    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund(anlass.code(), Optional.of("ZW6")));
    assertThat(vorgang.antworten()).containsExactly(new Utilmd.Antwortstatus("A51", "E_0623"));
  }

  @Test
  void anmeldebestaetigungMitMesslokation() {
    var melo = KENNUNGEN.melo();
    var messstellenbetreiber = KENNUNGEN.codenummer();
    var vorgang =
        vorgang(
            partner.anmeldebestaetigung(
                KOPF,
                "V7",
                MALO,
                BEGINN,
                Anlass.WECHSEL,
                Optional.of(new Messung(melo, messstellenbetreiber))),
            55002);

    assertThat(vorgang.messlokationen()).containsExactly(melo);
    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("E03", Optional.of("ZW7")));
  }

  static Stream<Named<Ablehnung>> ablehnungen() {
    return Stream.of(
        Named.of("A02", new Ablehnung.Einfach("A02")),
        Named.of("A07", new Ablehnung.Einfach("A07")),
        Named.of(
            "A06", new Ablehnung.AndereAnmeldung(BEGINN, Instant.parse("2026-11-24T10:00:00Z"))),
        Named.of("A05", new Ablehnung.Produktpaket(2, Testnachrichten.PRODUKT_BILANZKREIS)),
        Named.of("A50", new Ablehnung.Widerspruch("A35", ALTLIEFERANT)));
  }

  @ParameterizedTest
  @MethodSource("ablehnungen")
  void anmeldeablehnung(Ablehnung ablehnung) {
    var vorgang = vorgang(partner.anmeldeablehnung(KOPF, "V7", Anlass.WECHSEL, ablehnung), 55003);

    assertThat(vorgang.bezugsvorgang()).contains("V7");
    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("E03", Optional.of("ZW4")));
    var antwort = vorgang.antworten().getFirst();
    switch (ablehnung) {
      case Ablehnung.Einfach(var code) -> {
        assertThat(antwort).isEqualTo(new Utilmd.Antwortstatus(code, "E_0622"));
        assertThat(vorgang.sequenzen()).isEmpty();
        assertThat(vorgang.beteiligte()).isEmpty();
      }
      case Ablehnung.AndereAnmeldung(var lieferbeginn, var naechste) -> {
        assertThat(antwort).isEqualTo(new Utilmd.Antwortstatus("A06", "E_0622"));
        assertThat(vorgang.lieferbeginnInBearbeitung()).contains(lieferbeginn);
        assertThat(vorgang.naechsteBearbeitung()).contains(naechste);
      }
      case Ablehnung.Produktpaket(var paket, var produkt) -> {
        assertThat(antwort).isEqualTo(new Utilmd.Antwortstatus("A05", "E_0622"));
        assertThat(vorgang.sequenzen())
            .containsExactly(
                new Utilmd.Sequenz(
                    "Z79",
                    Optional.of(Integer.toString(paket)),
                    Optional.of(new Utilmd.Produkt(produkt, "Z11")),
                    List.of()));
      }
      case Ablehnung.Widerspruch(var code, var altlieferant) -> {
        assertThat(antwort).isEqualTo(new Utilmd.Antwortstatus("A50", "E_0623"));
        assertThat(vorgang.antwortDesDritten()).contains(new Utilmd.Antwortstatus(code, "E_0624"));
        assertThat(vorgang.beteiligte())
            .containsExactly(new Utilmd.Beteiligter.Marktpartner("VY", altlieferant));
      }
    }
  }

  @Test
  void existierendeZuordnung() {
    var vorgang = vorgang(partner.existierendeZuordnung(KOPF, "V7", MALO, ALTLIEFERANT), 55036);

    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("Z26", Optional.empty()));
    assertThat(vorgang.marktlokationen()).containsExactly(MALO);
    assertThat(vorgang.bezugsvorgang()).contains("V7");
    assertThat(vorgang.beteiligte())
        .containsExactly(new Utilmd.Beteiligter.Marktpartner("VY", ALTLIEFERANT));
  }

  @Test
  void beendigungsanfrage() {
    var kopf = new Vorgangskopf(NETZBETREIBER, ALTLIEFERANT, "0f3c9a5e7b2d4c18a6e1f09b3d7c5a21");
    var kunde = new Utilmd.Name(List.of("Beispiel", "Erika"), "Z01");

    var vorgang =
        vorgang(
            partner.beendigungsanfrage(
                kopf, MALO, BEGINN, LocalDate.of(2026, 11, 23), Anlass.EINZUG, kunde, LIEFERANT),
            55010);

    assertThat(vorgang.vorgangsnummer()).isEqualTo("0f3c9a5e7b2d4c18a6e1f09b3d7c5a21");
    assertThat(vorgang.ende()).contains(BEGINN);
    assertThat(vorgang.uebertragungstagAnmeldung()).contains(LocalDate.of(2026, 11, 23));
    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("E01", Optional.of("ZW4")));
    assertThat(vorgang.beteiligte())
        .containsExactly(
            new Utilmd.Beteiligter.Kunde("Z09", kunde, Optional.empty()),
            new Utilmd.Beteiligter.Marktpartner("VY", LIEFERANT));
  }

  @Test
  void beendigung() {
    var vorgang =
        vorgang(
            partner.beendigung(new Vorgangskopf(NETZBETREIBER, ALTLIEFERANT, "B2"), MALO, BEGINN),
            55037);

    assertThat(vorgang.ende()).contains(BEGINN);
    assertThat(vorgang.marktlokationen()).containsExactly(MALO);
    assertThat(vorgang.transaktionsgrund())
        .contains(new Utilmd.Transaktionsgrund("ZC8", Optional.of("ZW4")));
    assertThat(vorgang.bezugsvorgang()).isEmpty();
  }

  @Test
  void zaehlerstand() {
    var melo = KENNUNGEN.melo();
    var ablesung = Instant.parse("2026-12-31T23:00:00Z");

    var nachricht =
        lies(
            partner.zaehlerstand(
                NETZBETREIBER, LIEFERANT, melo, ablesung, new BigDecimal("12345.678"), "Z-12/3"));

    var mscons = (Mscons) nachricht;
    assertThat(mscons.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13017));
    var reihe = mscons.messreihen().getFirst();
    assertThat(reihe.meldepunkt()).isEqualTo(melo);
    assertThat(reihe.positionen().getFirst().werte())
        .containsExactly(
            new Mscons.Messwert(
                Mscons.Messwertstatus.WAHRER_WERT,
                new BigDecimal("12345.678"),
                Optional.empty(),
                new Mscons.Nutzungszeitpunkt(ablesung)));
  }

  @Test
  void nachrichtendatumIstAufMinutenGekuerzt() {
    var utilmd = (Utilmd) lies(partner.beendigung(KOPF, MALO, BEGINN));

    assertThat(utilmd.nachrichtendatum()).isEqualTo(Instant.parse("2026-11-23T08:15:00Z"));
    assertThat(utilmd.dokumentennummer()).isEqualTo(KOPF.vorgangsnummer());
  }

  @ParameterizedTest
  @ValueSource(strings = {"A05", "A06", "A50", "A99", "Z14", "a02"})
  void einfacheAblehnungNurOhneFolgeangaben(String code) {
    assertThatIllegalArgumentException().isThrownBy(() -> new Ablehnung.Einfach(code));
  }

  @Test
  void eingabenOhneAhbWertWerdenAbgewiesen() {
    var melo = KENNUNGEN.melo();

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Vorgangskopf(NETZBETREIBER, LIEFERANT, ""));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Vorgangskopf(NETZBETREIBER, LIEFERANT, "V".repeat(36)));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Ablehnung.Produktpaket(0, Testnachrichten.PRODUKT_BILANZKREIS));
    assertThatIllegalArgumentException().isThrownBy(() -> new Ablehnung.Produktpaket(1, ""));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            partner.zaehlerstand(
                NETZBETREIBER, LIEFERANT, melo, BEGINN, new BigDecimal("-1"), "Z1"));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            partner.zaehlerstand(
                NETZBETREIBER, LIEFERANT, melo, BEGINN, new BigDecimal("1.2345"), "Z1"));
  }

  private static Utilmd.Vorgang vorgang(Rohnachricht rohnachricht, int pruefidentifikator) {
    var utilmd = (Utilmd) lies(rohnachricht);
    assertThat(utilmd.absender()).isEqualTo(NETZBETREIBER);
    var vorgang = utilmd.vorgaenge().getFirst();
    assertThat(utilmd.vorgaenge()).hasSize(1);
    assertThat(vorgang.pruefidentifikator()).isEqualTo(new Pruefidentifikator(pruefidentifikator));
    return vorgang;
  }

  private static Nachricht lies(Rohnachricht rohnachricht) {
    var bytes =
        new Testinterchange(KENNUNGEN, Instant.parse("2026-11-23T08:16:00Z"))
            .bytes(NETZBETREIBER, LIEFERANT, rohnachricht);
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      return new Nachrichtenleser().lesen(new Nachrichtensammler(leser).next());
    }
  }
}
