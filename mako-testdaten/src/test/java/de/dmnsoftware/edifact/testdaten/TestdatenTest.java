package de.dmnsoftware.edifact.testdaten;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TestdatenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final Instant LIEFERBEGINN = Instant.parse("2026-12-31T23:00:00Z");

  private final Testkennungen kennungen = new Testkennungen(42);
  private final Testnachrichten nachrichten = new Testnachrichten(JETZT);
  private final Testinterchange interchange = new Testinterchange(kennungen, JETZT);

  @Test
  void lieferantenwechselLaesstSichLesen() {
    var lieferant = kennungen.codenummer();
    var netzbetreiber = kennungen.codenummer();
    var anmeldung = nachrichten.anmeldung(lieferant, netzbetreiber, kennungen.malo(), LIEFERBEGINN);
    var bestaetigung =
        nachrichten.antwort(
            anmeldung, new Pruefidentifikator(55002), new Utilmd.Antwortstatus("A01", "E_0623"));

    assertThat(lies(interchange.bytes(lieferant, netzbetreiber, anmeldung)))
        .containsExactly(anmeldung);
    assertThat(lies(interchange.bytes(netzbetreiber, lieferant, bestaetigung)))
        .containsExactly(bestaetigung);
    assertThat(bestaetigung.absender()).isEqualTo(netzbetreiber);
    assertThat(bestaetigung.vorgaenge().getFirst().bezugsvorgang())
        .contains(anmeldung.vorgaenge().getFirst().vorgangsnummer());
  }

  @Test
  void abmeldungTraegtEndeUndTransaktionsgrund() {
    var abmeldung =
        nachrichten.abmeldung(
            kennungen.codenummer(), kennungen.codenummer(), kennungen.malo(), LIEFERBEGINN, "E03");

    assertThat(abmeldung.vorgaenge().getFirst().ende()).contains(LIEFERBEGINN);
    assertThat(lies(interchange.bytes(abmeldung.absender(), abmeldung.empfaenger(), abmeldung)))
        .containsExactly(abmeldung);
  }

  @Test
  void messwerteMitKommaAlsDezimalzeichen() {
    var msb = kennungen.codenummer();
    var lieferant = kennungen.codenummer();
    var lastgang =
        nachrichten.lastgang(
            msb,
            lieferant,
            kennungen.malo(),
            LIEFERBEGINN,
            List.of(new BigDecimal("1.250"), new BigDecimal("0.875")));
    var stand =
        nachrichten.zaehlerstand(
            msb, lieferant, kennungen.melo(), LIEFERBEGINN, new BigDecimal("4711.5"));

    var bytes =
        interchange
            .mitTrennzeichen(Trennzeichen.ausUna(":+,? '"))
            .bytes(msb, lieferant, lastgang, stand);

    assertThat(lies(bytes)).containsExactly(lastgang, stand);
    assertThat(lastgang.messreihen().getFirst().positionen().getFirst().werte())
        .extracting(Mscons.Messwert::zeit)
        .containsExactly(
            new Mscons.Messperiode(LIEFERBEGINN, LIEFERBEGINN.plusSeconds(900)),
            new Mscons.Messperiode(LIEFERBEGINN.plusSeconds(900), LIEFERBEGINN.plusSeconds(1800)));
    assertThat(new InterchangeLeser(new ByteArrayInputStream(bytes)).kopf().anwendungsreferenz())
        .contains("TL");
  }

  @Test
  void lastgangMitErsatzwertUndLuecke() {
    var msb = kennungen.codenummer();
    var lieferant = kennungen.codenummer();
    var werte =
        List.of(
            nachrichten.viertelstunde(
                LIEFERBEGINN, new BigDecimal("1.250"), Mscons.Messwertstatus.WAHRER_WERT),
            nachrichten.viertelstunde(
                LIEFERBEGINN.plusSeconds(900),
                new BigDecimal("1.000"),
                Mscons.Messwertstatus.ERSATZWERT),
            nachrichten.viertelstunde(
                LIEFERBEGINN.plusSeconds(2700),
                new BigDecimal("0.500"),
                Mscons.Messwertstatus.VORLAEUFIGER_WERT));
    var lastgang = nachrichten.lastgang(msb, lieferant, kennungen.malo(), werte);

    assertThat(lies(interchange.bytes(msb, lieferant, lastgang))).containsExactly(lastgang);
    assertThat(lastgang.messreihen().getFirst().uebertragungszeitraum())
        .contains(new Mscons.Messperiode(LIEFERBEGINN, LIEFERBEGINN.plusSeconds(3600)));
    assertThat(lastgang.messreihen().getFirst().positionen().getFirst().werte())
        .extracting(Mscons.Messwert::status)
        .containsExactly(
            Mscons.Messwertstatus.WAHRER_WERT,
            Mscons.Messwertstatus.ERSATZWERT,
            Mscons.Messwertstatus.VORLAEUFIGER_WERT);
  }

  @Test
  void schreibtInEinenStrom() throws IOException {
    var lieferant = kennungen.codenummer();
    var netzbetreiber = kennungen.codenummer();
    var anmeldung = nachrichten.anmeldung(lieferant, netzbetreiber, kennungen.malo(), LIEFERBEGINN);
    var ausgabe = new ByteArrayOutputStream();

    interchange.schreibe(ausgabe, lieferant, netzbetreiber, anmeldung);

    assertThat(lies(ausgabe.toByteArray())).containsExactly(anmeldung);
  }

  @Test
  void abwandlungenLassenDasOriginalUnveraendert() {
    var lieferant = kennungen.codenummer();
    var netzbetreiber = kennungen.codenummer();
    var anmeldung = nachrichten.anmeldung(lieferant, netzbetreiber, kennungen.malo(), LIEFERBEGINN);

    interchange.produktiv().mitTrennzeichen(Trennzeichen.ausUna("*#,! ~"));
    var bytes = interchange.bytes(lieferant, netzbetreiber, anmeldung);

    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    assertThat(leser.trennzeichen()).isEqualTo(Trennzeichen.STANDARD);
    assertThat(leser.kopf().test()).isTrue();
  }

  @Test
  void antwortenAufEmpfangeneDateien() {
    var lieferant = kennungen.codenummer();
    var netzbetreiber = kennungen.codenummer();
    var anmeldung = nachrichten.anmeldung(lieferant, netzbetreiber, kennungen.malo(), LIEFERBEGINN);
    var aperak = nachrichten.fehlermeldung(anmeldung, "T1", JETZT, netzbetreiber, lieferant, "Z29");
    var contrl = nachrichten.bestaetigung("T1", lieferant, netzbetreiber);

    var bytes = interchange.produktiv().bytes(netzbetreiber, lieferant, aperak, contrl);

    assertThat(lies(bytes)).containsExactly(aperak, contrl);
    assertThat(new InterchangeLeser(new ByteArrayInputStream(bytes)).kopf().test()).isFalse();
    assertThat(aperak.anwendungsfehler().getFirst().dokumentennummer())
        .isEqualTo(anmeldung.dokumentennummer());
  }

  @Test
  void gleicheSaatGleicheKennungen() {
    var erste = new Testkennungen(7);
    var zweite = new Testkennungen(7);

    assertThat(List.of(erste.malo(), erste.melo(), erste.codenummer(), erste.referenz()))
        .isEqualTo(List.of(zweite.malo(), zweite.melo(), zweite.codenummer(), zweite.referenz()));
  }

  private static List<Nachricht> lies(byte[] bytes) {
    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var nachrichtenleser = new Nachrichtenleser(leser.trennzeichen());
    List<Nachricht> gelesen = new ArrayList<>();
    new Nachrichtensammler(leser)
        .forEachRemaining(rohling -> gelesen.add(nachrichtenleser.lesen(rohling)));
    return gelesen;
  }
}
