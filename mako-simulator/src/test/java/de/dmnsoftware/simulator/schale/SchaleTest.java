package de.dmnsoftware.simulator.schale;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.simulator.messstellenbetreiber.Messstellenbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Altlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Marktlokation;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Netzgebiet;
import de.dmnsoftware.simulator.netzbetreiber.Zuordnung;
import de.dmnsoftware.simulator.postfach.Postfach.Datei;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class SchaleTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:15:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);
  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final Testkennungen kennungen = new Testkennungen(57);
  private final MarktpartnerId netzbetreiber = kennungen.codenummer();
  private final MarktpartnerId wir = kennungen.codenummer();
  private final MarktpartnerId fremd = kennungen.codenummer();
  private final MaloId malo = kennungen.malo();
  private final String melo = kennungen.melo().id();
  private final Verhalten verhalten =
      new Verhalten(Aperakmodus.NORMAL, new Antwortmodus.Normal(), Altlieferantmodus.ZUSTIMMEN);
  private final AtomicInteger nummern = new AtomicInteger();
  private final Uhr uhr = new Uhr(JETZT);

  static final class Uhr extends Clock {

    private Instant jetzt;

    Uhr(Instant jetzt) {
      this.jetzt = jetzt;
    }

    Instant stellen(Instant neu) {
      jetzt = neu;
      return neu;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return jetzt;
    }
  }

  @Test
  void freieMarktlokationErgibtAnerkennungBestaetigungUndZumBeginnDenAnfangsstand() {
    var schale = schale(frei());

    var dateien = schale.verarbeite(anmeldung(), JETZT);

    assertThat(dateien).extracting(SchaleTest::art).containsExactly("312", "55002");
    assertThat(dateien).allSatisfy(datei -> assertThat(empfaenger(datei)).isEqualTo(wir));
    var bestaetigung = (Utilmd) lesen(dateien.get(1));
    assertThat(bestaetigung.absender()).isEqualTo(netzbetreiber);
    assertThat(bestaetigung.vorgaenge().getFirst().beginn())
        .contains(BEGINN.atStartOfDay(DEUTSCHE_ZEIT).toInstant());
    assertThat(bestaetigung.vorgaenge().getFirst().messlokationen())
        .extracting(MeloId::id)
        .containsExactly(melo);
    assertThat(schale.tick(uhr.stellen(beginn().minusSeconds(60)))).isEmpty();
    var anfangsstand = schale.tick(uhr.stellen(beginn()));
    assertThat(anfangsstand).extracting(SchaleTest::art).containsExactly("13017");
    var stand = (Mscons) lesen(anfangsstand.getFirst());
    assertThat(stand.nachrichtendatum()).isEqualTo(beginn());
    assertThat(stand.messreihen().getFirst().meldepunkt().id()).isEqualTo(melo);
    assertThat(dateien.get(0).name())
        .startsWith("APERAK__" + netzbetreiber.id() + "_" + wir.id() + "_20261123_");
  }

  @Test
  void anerkennungVerweistAufUnsereDateiUndUnserenVorgang() {
    var schale = schale(frei());
    var anmeldung = new Testnachrichten(JETZT).anmeldung(wir, netzbetreiber, malo, beginn());
    var interchange =
        new Testinterchange(new Testkennungen(5), JETZT).bytes(wir, netzbetreiber, anmeldung);

    var aperak =
        (Aperak) lesen(schale.verarbeite(new Datei("an.txt", interchange), JETZT).getFirst());

    assertThat(aperak.dokumentenname()).isEqualTo("312");
    assertThat(aperak.bezugDokument()).contains(anmeldung.dokumentennummer());
    assertThat(aperak.bezugVorgang()).contains(anmeldung.vorgaenge().getFirst().vorgangsnummer());
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(interchange))) {
      assertThat(aperak.bezugDatenaustausch()).isEqualTo(leser.kopf().referenz());
    }
  }

  @Test
  void fremderAltlieferantStimmtImSimulatorZuUndBekommtNichts() {
    var schale = schale(zugeordnet(fremd.id()));

    var dateien = schale.verarbeite(anmeldung(), JETZT);

    assertThat(dateien).extracting(SchaleTest::art).containsExactly("312", "55036", "55002");
    assertThat(dateien).allSatisfy(datei -> assertThat(empfaenger(datei)).isEqualTo(wir));
  }

  @Test
  void altlieferantSchweigtBisZurFiktionUm9Uhr() {
    verhalten.umschalten(Altlieferantmodus.SCHWEIGEN);
    var schale = schale(zugeordnet(fremd.id()));

    assertThat(schale.verarbeite(anmeldung(), JETZT))
        .extracting(SchaleTest::art)
        .containsExactly("312", "55036");
    assertThat(schale.tick(uhr.stellen(Instant.parse("2026-11-24T07:59:00Z")))).isEmpty();
    assertThat(schale.tick(uhr.stellen(Instant.parse("2026-11-24T08:01:00Z"))))
        .extracting(SchaleTest::art)
        .containsExactly("55002");
  }

  @Test
  void fremdanmeldungFragtUnsAlsAltlieferantenUndUnsereZustimmungBeendet() {
    var schale = schale(zugeordnet(wir.id()));

    var anfrage = schale.fremdanmeldung(malo.id(), BEGINN, fremd.id(), JETZT);

    assertThat(anfrage).extracting(SchaleTest::art).containsExactly("55010");
    var beendigungsanfrage = ((Utilmd) lesen(anfrage.getFirst())).vorgaenge().getFirst();
    assertThat(beendigungsanfrage.marktlokationen()).containsExactly(malo);

    var antwort = schale.verarbeite(zustimmung(beendigungsanfrage.vorgangsnummer()), JETZT);

    assertThat(antwort).extracting(SchaleTest::art).containsExactly("312", "55037");
    assertThat(schale.tick(uhr.stellen(beginn())))
        .extracting(SchaleTest::art)
        .containsExactly("13017");
    assertThat(antwort).allSatisfy(datei -> assertThat(empfaenger(datei)).isEqualTo(wir));
  }

  @Test
  void uebergangenerWiderspruchSchicktDie55037ErstImFolgendenTakt() {
    verhalten.umschalten(Widerspruchsmodus.UEBERGEHEN);
    var schale = schale(zugeordnet(wir.id()));
    var anfrage = schale.fremdanmeldung(malo.id(), BEGINN, fremd.id(), JETZT);
    var vorgangsnummer =
        ((Utilmd) lesen(anfrage.getFirst())).vorgaenge().getFirst().vorgangsnummer();

    assertThat(schale.verarbeite(beendigungsantwort(vorgangsnummer, 55012, "A35"), JETZT))
        .extracting(SchaleTest::art)
        .containsExactly("312");
    assertThat(schale.tick(JETZT)).isEmpty();
    assertThat(schale.tick(JETZT)).extracting(SchaleTest::art).containsExactly("55037");
  }

  @Test
  void ablehnungKommtAls55003MitCode() {
    verhalten.umschalten(new Antwortmodus.Ablehnen(Ablehnungscode.A02));
    var schale = schale(frei());

    var dateien = schale.verarbeite(anmeldung(), JETZT);

    assertThat(dateien).extracting(SchaleTest::art).containsExactly("312", "55003");
    var ablehnung = ((Utilmd) lesen(dateien.get(1))).vorgaenge().getFirst();
    assertThat(ablehnung.antworten()).extracting(Utilmd.Antwortstatus::code).contains("A02");
  }

  @Test
  void abweisungDerAperakIstEine313OhneWeitereAntwort() {
    verhalten.umschalten(Aperakmodus.ABWEISEN);
    var schale = schale(frei());

    var dateien = schale.verarbeite(anmeldung(), JETZT);

    assertThat(dateien)
        .singleElement()
        .satisfies(datei -> {
          var aperak = (Aperak) lesen(datei);
          assertThat(aperak.dokumentenname()).isEqualTo("313");
          assertThat(aperak.anwendungsfehler())
              .extracting(Aperak.Anwendungsfehler::fehlercode)
              .containsExactly("Z14");
        });
  }

  @Test
  void kaputteSyntaxHatEinenFalschenZaehler() {
    verhalten.umschalten(new Antwortmodus.Kaputt(Kaputtart.SYNTAX));
    var schale = schale(frei());

    var kaputt = schale.verarbeite(anmeldung(), JETZT).get(1);

    var fehler = catchThrowableOfType(EdifactSyntaxFehler.class, () -> lesen(kaputt));
    assertThat(fehler.grund()).isEqualTo(Grund.ZAEHLER_FALSCH);
  }

  @ParameterizedTest
  @EnumSource(
      value = Kaputtart.class,
      names = {"AHB", "FREMDE_REFERENZ"})
  void kaputteBestaetigungBleibtLesbarAberFalsch(Kaputtart art) {
    verhalten.umschalten(new Antwortmodus.Kaputt(art));
    var schale = schale(frei());

    var text = new String(schale.verarbeite(anmeldung(), JETZT).get(1).inhalt(), ISO_8859_1);

    if (art == Kaputtart.AHB) {
      assertThat(text).doesNotContain("DTM+92");
    } else {
      assertThat(text).contains("RFF+TN:UNBEKANNT00000000");
    }
  }

  @Test
  void unlesbareDateiBleibtOhneAntwort() {
    var schale = schale(frei());

    assertThat(
            schale.verarbeite(new Datei("kaputt.txt", "UNB+Quatsch".getBytes(ISO_8859_1)), JETZT))
        .isEmpty();
  }

  @Test
  void antwortenAnNichtErreichbareLieferantenBleibenImSimulator() {
    var schale = schale(frei());
    var vonFremd = new Testnachrichten(JETZT).anmeldung(fremd, netzbetreiber, malo, beginn());

    assertThat(
            schale.verarbeite(
                new Datei(
                    "f.txt",
                    new Testinterchange(kennungen, JETZT).bytes(fremd, netzbetreiber, vonFremd)),
                JETZT))
        .isEmpty();
  }

  private Schale schale(Marktlokation lokation) {
    var gebiet = new Netzgebiet(netzbetreiber.id(), List.of(lokation), Set.of());
    var nb =
        new Netzbetreiber(
            gebiet, Werktagsdateien.laden(), verhalten, () -> "NB" + nummern.incrementAndGet());
    return new Schale(
        nb,
        new Altlieferant(verhalten),
        new Messstellenbetreiber(netzbetreiber.id(), Map.of(malo.id(), melo)),
        verhalten,
        netzbetreiber.id(),
        Set.of(wir.id()),
        uhr);
  }

  private Marktlokation frei() {
    return new Marktlokation(malo.id(), Optional.empty(), true);
  }

  private Marktlokation zugeordnet(String lieferant) {
    return new Marktlokation(
        malo.id(), Optional.of(new Zuordnung(lieferant, LocalDate.of(2025, 1, 1))), true);
  }

  private Instant beginn() {
    return BEGINN.atStartOfDay(DEUTSCHE_ZEIT).toInstant();
  }

  private Datei anmeldung() {
    var anmeldung = new Testnachrichten(JETZT).anmeldung(wir, netzbetreiber, malo, beginn());
    return new Datei(
        "anmeldung.txt",
        new Testinterchange(kennungen, JETZT).bytes(wir, netzbetreiber, anmeldung));
  }

  private Datei zustimmung(String anfrage) {
    return beendigungsantwort(anfrage, 55011, "A36");
  }

  private Datei beendigungsantwort(String anfrage, int pruefidentifikator, String code) {
    var utilmd =
        new Utilmd(
            new Nachrichtenkopf("Z1", Nachrichtenkennung.UTILMD),
            "E02",
            "DZ1",
            JETZT,
            wir,
            netzbetreiber,
            List.of(
                new Utilmd.Vorgang(
                    "VZ1",
                    new Pruefidentifikator(pruefidentifikator),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(new Utilmd.Antwortstatus(code, "E_0624")),
                    Optional.empty(),
                    List.of(malo),
                    List.of(),
                    Optional.of(anfrage),
                    List.of(),
                    List.of())));
    return new Datei(
        "zustimmung.txt", new Testinterchange(kennungen, JETZT).bytes(wir, netzbetreiber, utilmd));
  }

  private static Nachricht lesen(Datei datei) {
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
      var sammler = new Nachrichtensammler(leser);
      var nachricht = new Nachrichtenleser().lesen(sammler.next());
      assertThat(sammler.hasNext()).isFalse();
      return nachricht;
    }
  }

  private static MarktpartnerId empfaenger(Datei datei) {
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
      return leser.kopf().empfaenger();
    }
  }

  private static String art(Datei datei) {
    return switch (lesen(datei)) {
      case Aperak aperak -> aperak.dokumentenname();
      case Utilmd utilmd -> utilmd.vorgaenge().getFirst().pruefidentifikator().alsText();
      case Mscons mscons -> mscons.pruefidentifikator().alsText();
      case Nachricht andere -> andere.kopf().kennung().typ();
    };
  }
}
