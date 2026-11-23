package de.dmnsoftware.mako.prozesse.internal.domain.nachricht;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AnmeldungsbauTest {

  static final Briefkopf KOPF =
      new Briefkopf(
          new MarktpartnerId("9900000000011", Vergabestelle.BDEW),
          new MarktpartnerId("9900000000029", Vergabestelle.BDEW),
          "D1",
          Instant.parse("2026-11-23T09:00:00Z"));
  static final MaloId MALO = MaloId.mitPruefziffer("5123869678");

  @Test
  void anmeldungBeginntUmMitternachtDeutscherZeit() {
    var anmeldung = anmeldung(Wechselgrund.WECHSEL);
    var vorgang = anmeldung.vorgaenge().getFirst();

    assertThat(anmeldung.kategorie()).isEqualTo("E01");
    assertThat(anmeldung.dokumentennummer()).isEqualTo("D1");
    assertThat(vorgang.pruefidentifikator().alsText()).isEqualTo("55001");
    assertThat(vorgang.vorgangsnummer()).isEqualTo("V1");
    assertThat(vorgang.beginn()).contains(Instant.parse("2026-11-30T23:00:00Z"));
    assertThat(vorgang.marktlokationen()).containsExactly(MALO);
    assertThat(vorgang.transaktionsgrund()).map(Utilmd.Transaktionsgrund::grund).contains("E03");
  }

  @Test
  void einzugHatEinenEigenenTransaktionsgrund() {
    assertThat(anmeldung(Wechselgrund.EINZUG).vorgaenge().getFirst().transaktionsgrund())
        .map(Utilmd.Transaktionsgrund::grund)
        .contains("E01");
  }

  @Test
  void kundenartBestimmtDieGruppenzuordnungNachEnwg() {
    assertThat(gruppenzuordnung(Kundenart.HAUSHALT)).contains("Z15");
    assertThat(gruppenzuordnung(Kundenart.KEIN_HAUSHALT)).contains("Z18");
  }

  @Test
  void korrespondenzanschriftStehtNurBeimKundenZ04() {
    assertThat(anmeldung(Wechselgrund.WECHSEL).vorgaenge().getFirst().beteiligte())
        .map(Utilmd.Beteiligter.Kunde.class::cast)
        .satisfiesExactly(
            kunde -> {
              assertThat(kunde.rolle()).isEqualTo("Z09");
              assertThat(kunde.anschrift()).isEmpty();
            },
            kunde -> {
              assertThat(kunde.rolle()).isEqualTo("Z04");
              assertThat(kunde.anschrift()).contains(Testnachrichten.ANSCHRIFT);
            });
  }

  @Test
  void zustimmungIst55011MitEnde() {
    var vorgang =
        Beendigungsantwortbau.bauen(
                KOPF,
                "V2",
                MALO,
                "NB-1",
                "E03",
                new Beendigungsentscheidung.Zustimmung("A36", LocalDate.of(2026, 12, 1)))
            .vorgaenge()
            .getFirst();

    assertThat(vorgang.pruefidentifikator().alsText()).isEqualTo("55011");
    assertThat(vorgang.ende()).contains(Instant.parse("2026-11-30T23:00:00Z"));
    assertThat(vorgang.bezugsvorgang()).contains("NB-1");
    assertThat(vorgang.antworten()).containsExactly(new Utilmd.Antwortstatus("A36", "E_0624"));
  }

  @Test
  void widerspruchIst55012OhneEnde() {
    var vorgang =
        Beendigungsantwortbau.bauen(
                KOPF, "V3", MALO, "NB-2", "E01", new Beendigungsentscheidung.Widerspruch("A43"))
            .vorgaenge()
            .getFirst();

    assertThat(vorgang.pruefidentifikator().alsText()).isEqualTo("55012");
    assertThat(vorgang.ende()).isEmpty();
    assertThat(vorgang.antworten()).containsExactly(new Utilmd.Antwortstatus("A43", "E_0624"));
  }

  private static Optional<String> gruppenzuordnung(Kundenart kundenart) {
    return anmeldung(Wechselgrund.WECHSEL, kundenart).vorgaenge().getFirst().sequenzen().stream()
        .filter(sequenz -> sequenz.handlung().equals("Z01"))
        .flatMap(sequenz -> sequenz.merkmale().stream())
        .findFirst()
        .flatMap(Utilmd.Merkmal::merkmal);
  }

  static Utilmd anmeldung(Wechselgrund grund) {
    return anmeldung(grund, Kundenart.HAUSHALT);
  }

  static Utilmd anmeldung(Wechselgrund grund, Kundenart kundenart) {
    return Anmeldungsbau.bauen(
        KOPF,
        "V1",
        MALO,
        LocalDate.of(2026, 12, 1),
        grund,
        kundenart,
        Testnachrichten.KUNDE,
        Testnachrichten.ANSCHRIFT,
        Testnachrichten.BILANZKREIS);
  }
}
