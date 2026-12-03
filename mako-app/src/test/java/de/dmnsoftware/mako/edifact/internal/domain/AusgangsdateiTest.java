package de.dmnsoftware.mako.edifact.internal.domain;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AusgangsdateiTest {

  private static final Instant ERSTELLT = Instant.parse("2026-11-23T08:16:00Z");

  private final Testkennungen kennungen = new Testkennungen(5);
  private final MarktpartnerId wir = kennungen.codenummer();
  private final MarktpartnerId netzbetreiber = kennungen.codenummer();
  private final Testnachrichten nachrichten = new Testnachrichten(ERSTELLT);

  @Test
  void contrlGehtAuchAnEineKaputteKennung() {
    var empfaenger = new Contrl.Partnerangabe("9900000000001", "500");
    var contrl =
        new Contrl(
            new Nachrichtenkopf("C1", Nachrichtenkennung.CONTRL),
            new Contrl.Uebertragungsdateiantwort(
                "REF7",
                empfaenger,
                Contrl.Partnerangabe.aus(wir),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.of(12),
                Optional.of("UNB"),
                Optional.of(new Contrl.Fehlerstelle(2, OptionalInt.of(1)))),
            List.of());
    var auftrag = UUID.randomUUID();

    var datei =
        Ausgangsdatei.fuer(
            ContrlZumVersand.aus(auftrag, "demo", new Umschlag(wir, empfaenger), contrl, ERSTELLT),
            wir,
            "4711",
            ERSTELLT);

    assertThat(datei.auftrag()).isEqualTo(auftrag);
    assertThat(datei.mandant()).isEqualTo("demo");
    assertThat(datei.dateiname())
        .isEqualTo("CONTRL__" + wir.id() + "_9900000000001_20261123_4711.txt");
    assertThat(new String(datei.inhalt(), ISO_8859_1))
        .startsWith("UNB+UNOC:3+" + wir.id() + ":500+9900000000001:500+261123:0816+4711'UNH+C1+")
        .contains("UCI+REF7+9900000000001:500+")
        .endsWith("UNZ+1+4711'");
  }

  @Test
  void auftragDarfMitSekundenErstelltWerden() {
    var mitten = Instant.parse("2026-11-23T08:16:42.123Z");
    var aperak =
        nachrichten.fehlermeldung(
            nachrichten.anmeldung(netzbetreiber, wir, kennungen.malo(), ERSTELLT),
            "REF1",
            ERSTELLT,
            wir,
            netzbetreiber,
            "Z29");

    var auftrag =
        AntwortdateiZumVersand.aus(
            UUID.randomUUID(),
            "demo",
            new Umschlag(wir, Contrl.Partnerangabe.aus(netzbetreiber)),
            List.of(aperak),
            mitten);

    assertThat(auftrag.aperaks()).containsExactly(aperak);
  }

  @Test
  void utilmdGehtAlsEinzigeNachrichtInIhreDatei() {
    var anmeldung = nachrichten.anmeldung(wir, netzbetreiber, kennungen.malo(), ERSTELLT);
    var auftrag = UUID.randomUUID();

    var datei =
        Ausgangsdatei.fuer(
            UtilmdZumVersand.aus(
                auftrag,
                "demo",
                new Umschlag(wir, Contrl.Partnerangabe.aus(netzbetreiber)),
                anmeldung,
                ERSTELLT),
            wir,
            "4712",
            ERSTELLT);

    assertThat(datei.empfaenger()).isEqualTo(netzbetreiber.id());
    assertThat(datei.dateiname())
        .isEqualTo("UTILMD__" + wir.id() + "_" + netzbetreiber.id() + "_20261123_4712.txt");
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
      var sammler = new Nachrichtensammler(leser);
      assertThat(new Nachrichtenleser().lesen(sammler.next())).isEqualTo(anmeldung);
      assertThat(sammler.hasNext()).isFalse();
    }
  }

  @Test
  void antwortdateiTraegtAlleAperakInEinerDatei() {
    var bezug =
        nachrichten.zaehlerstand(netzbetreiber, wir, kennungen.melo(), ERSTELLT, BigDecimal.TEN);
    var erste = anerkennung(bezug, "A1");
    var zweite = anerkennung(bezug, "A2");

    var datei =
        Ausgangsdatei.fuer(
            AntwortdateiZumVersand.aus(
                UUID.randomUUID(),
                "demo",
                new Umschlag(wir, Contrl.Partnerangabe.aus(netzbetreiber)),
                List.of(erste, zweite),
                ERSTELLT),
            wir,
            "12",
            ERSTELLT);

    assertThat(datei.dateiname()).startsWith("APERAK__").endsWith("_20261123_12.txt");
    assertThat(lies(datei.inhalt())).containsExactly(erste, zweite);
  }

  @Test
  void dateinameEnthaeltNurUnbedenklicheZeichen() {
    var empfaenger = new Contrl.Partnerangabe("../x/" + "9".repeat(40), "500");
    var contrl = nachrichten.bestaetigung("REF7", wir, wir);

    var datei =
        Ausgangsdatei.fuer(
            ContrlZumVersand.aus(
                UUID.randomUUID(), "demo", new Umschlag(wir, empfaenger), contrl, ERSTELLT),
            wir,
            "1",
            ERSTELLT);

    assertThat(datei.dateiname())
        .matches("[A-Za-z0-9_.-]+")
        .contains("_---x-" + "9".repeat(30) + "_");
  }

  @Test
  void ohneAperakEntstehtKeinAuftrag() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            AntwortdateiZumVersand.aus(
                UUID.randomUUID(),
                "demo",
                new Umschlag(wir, Contrl.Partnerangabe.aus(wir)),
                List.of(),
                ERSTELLT));
  }

  @Test
  void vorgeschlagenerAbsenderBleibtWennErZumMandantenGehoert() {
    var zweite = kennungen.codenummer();

    assertThat(Ausgangsdatei.absender(zweite, List.of(wir, zweite))).isEqualTo(zweite);
  }

  @Test
  void fremderAbsenderWirdDurchDieErsteEigeneMpIdErsetzt() {
    var zweite = kennungen.codenummer();

    assertThat(Ausgangsdatei.absender(netzbetreiber, List.of(wir, zweite))).isEqualTo(wir);
  }

  @Test
  void ohneEigeneMpIdGibtEsKeinenVersand() {
    assertThatIllegalStateException()
        .isThrownBy(() -> Ausgangsdatei.absender(wir, List.of()))
        .withMessageContaining("keine eigene MP-ID");
  }

  @Test
  void unbTraegtDenGewaehltenAbsender() {
    var contrl = nachrichten.bestaetigung("REF7", netzbetreiber, netzbetreiber);

    var datei =
        Ausgangsdatei.fuer(
            ContrlZumVersand.aus(
                UUID.randomUUID(),
                "demo",
                new Umschlag(netzbetreiber, Contrl.Partnerangabe.aus(netzbetreiber)),
                contrl,
                ERSTELLT),
            wir,
            "5",
            ERSTELLT);

    assertThat(new String(datei.inhalt(), ISO_8859_1))
        .startsWith("UNB+UNOC:3+" + wir.id() + ":500+" + netzbetreiber.id() + ":500+");
    assertThat(datei.dateiname()).startsWith("CONTRL__" + wir.id() + "_");
  }

  private Aperak anerkennung(Nachricht bezug, String referenz) {
    var fehlermeldung =
        nachrichten.fehlermeldung(bezug, "REF7", ERSTELLT, wir, netzbetreiber, "Z29");
    return new Aperak(
        new Nachrichtenkopf(referenz, Nachrichtenkennung.APERAK),
        "312",
        fehlermeldung.dokumentennummer(),
        fehlermeldung.nachrichtendatum(),
        fehlermeldung.bezugDatenaustausch(),
        fehlermeldung.bezugsdatum(),
        Optional.of("D1"),
        Optional.empty(),
        wir,
        netzbetreiber,
        List.of());
  }

  private static List<Nachricht> lies(byte[] bytes) {
    var gelesen = new ArrayList<Nachricht>();
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var sammler = new Nachrichtensammler(leser);
      var nachrichtenleser = new Nachrichtenleser();
      sammler.forEachRemaining(rohling -> gelesen.add(nachrichtenleser.lesen(rohling)));
    }
    return gelesen;
  }
}
