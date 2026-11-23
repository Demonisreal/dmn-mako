package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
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
import de.dmnsoftware.simulator.schale.Schale;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SimulatorantwortenTest {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");
  private static final LocalDate BEGINN = LocalDate.of(2026, 10, 7);
  private static final MarktpartnerId NETZBETREIBER = Pruefumgebung.PARTNER;
  private static final MarktpartnerId WIR = Pruefumgebung.WIR;
  private static final Instant EMPFANGEN =
      BEGINN.atStartOfDay(DEUTSCHE_ZEIT).toInstant().plusSeconds(60);

  static Stream<Arguments> antworten() {
    return Stream.of(
        Arguments.of("freie Marktlokation", new Lauf(null, Antworten.NORMAL), "APERAK 55002 13017"),
        Arguments.of("Ablehnung A02", new Lauf(null, Antworten.A02), "APERAK 55003"),
        Arguments.of("Ablehnung A05", new Lauf(null, Antworten.A05), "APERAK 55003"),
        Arguments.of("Ablehnung A06", new Lauf(null, Antworten.A06), "APERAK 55003"),
        Arguments.of("Ablehnung A07", new Lauf(null, Antworten.A07), "APERAK 55003"),
        Arguments.of("Abweisung", new Lauf(null, Antworten.ABWEISEN), "APERAK"),
        Arguments.of(
            "Widerspruch des Altlieferanten",
            new Lauf("fremd", Antworten.WIDERSPRUCH),
            "APERAK 55036 55003"),
        Arguments.of(
            "Zustimmung des Altlieferanten",
            new Lauf("fremd", Antworten.NORMAL),
            "APERAK 55036 55002 13017"),
        Arguments.of(
            "Fremdanmeldung mit unserer Zustimmung",
            new Lauf("wir", Antworten.NORMAL),
            "55010 APERAK 55037 13017"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("antworten")
  void jedeAntwortDesSimulatorsBestehtDieAhbPruefung(String fall, Lauf lauf, String arten) {
    var dateien = lauf.dateien();

    assertThat(dateien).extracting(SimulatorantwortenTest::art).containsExactly(arten.split(" "));
    assertThat(dateien).allSatisfy(SimulatorantwortenTest::pruefeFehlerfrei);
  }

  private static String art(Datei datei) {
    var rohling = Pruefumgebung.rohling(datei.inhalt());
    return Huelleneintrag.von(rohling).pruefidentifikator().orElse(rohling.kopf().kennung().typ());
  }

  private static void pruefeFehlerfrei(Datei datei) {
    var rohling = Pruefumgebung.rohling(datei.inhalt());
    var syntax = new Syntaxpruefer(Pruefumgebung.VERSION).pruefe(rohling);
    var ahb =
        new AhbPruefer(Pruefumgebung.VERSION, rohling.unb(), EMPFANGEN, Trennzeichen.STANDARD)
            .pruefe(rohling.kopf().kennung().typ(), syntax);
    assertThat(syntax.befunde()).as("Syntax " + datei.name()).isEmpty();
    assertThat(ahb.kopf().verstoesse()).as("Kopf " + datei.name()).isEmpty();
    assertThat(ahb.vorfaelle())
        .as(datei.name())
        .allSatisfy(ergebnis -> {
          assertThat(ergebnis).isInstanceOf(Vorfallergebnis.Geprueft.class);
          assertThat(((Vorfallergebnis.Geprueft) ergebnis).befund().verstoesse()).isEmpty();
        });
  }

  enum Antworten {
    NORMAL,
    A02,
    A05,
    A06,
    A07,
    ABWEISEN,
    WIDERSPRUCH
  }

  record Lauf(String zugeordnet, Antworten antworten) {

    List<Datei> dateien() {
      var kennungen = new Testkennungen(83);
      var fremd = kennungen.codenummer();
      var malo = kennungen.malo();
      var melo = kennungen.melo().id();
      var uhr = new Uhr(Pruefumgebung.JETZT);
      var verhalten = verhalten();
      var zuordnung =
          Optional.ofNullable(zugeordnet)
              .map(wer -> wer.equals("wir") ? WIR.id() : fremd.id())
              .map(lieferant -> new Zuordnung(lieferant, LocalDate.of(2025, 1, 1)));
      var gebiet =
          new Netzgebiet(
              NETZBETREIBER.id(), List.of(new Marktlokation(malo.id(), zuordnung, true)), Set.of());
      var nummern = new AtomicInteger();
      var netzbetreiber =
          new Netzbetreiber(
              gebiet, Werktagsdateien.laden(), verhalten, () -> "NB" + nummern.incrementAndGet());
      var schale =
          new Schale(
              netzbetreiber,
              new Altlieferant(verhalten),
              new Messstellenbetreiber(NETZBETREIBER.id(), Map.of(malo.id(), melo)),
              verhalten,
              NETZBETREIBER.id(),
              Set.of(WIR.id()),
              uhr);
      var dateien = new ArrayList<Datei>();
      if ("wir".equals(zugeordnet)) {
        var anfrage = schale.fremdanmeldung(malo.id(), BEGINN, fremd.id(), Pruefumgebung.JETZT);
        dateien.addAll(anfrage);
        dateien.addAll(schale.verarbeite(zustimmung(kennungen, malo), Pruefumgebung.JETZT));
      } else {
        var anmeldung =
            new Testnachrichten(Pruefumgebung.JETZT)
                .anmeldung(
                    WIR, NETZBETREIBER, malo, BEGINN.atStartOfDay(DEUTSCHE_ZEIT).toInstant());
        var datei =
            new Datei(
                "anmeldung.txt",
                new Testinterchange(kennungen, Pruefumgebung.JETZT)
                    .bytes(WIR, NETZBETREIBER, anmeldung));
        dateien.addAll(schale.verarbeite(datei, Pruefumgebung.JETZT));
      }
      dateien.addAll(schale.tick(uhr.stellen(BEGINN.atStartOfDay(DEUTSCHE_ZEIT).toInstant())));
      return dateien;
    }

    private Verhalten verhalten() {
      Antwortmodus modus =
          switch (antworten) {
            case A02 -> new Antwortmodus.Ablehnen(Ablehnungscode.A02);
            case A05 -> new Antwortmodus.Ablehnen(Ablehnungscode.A05);
            case A06 -> new Antwortmodus.Ablehnen(Ablehnungscode.A06);
            case A07 -> new Antwortmodus.Ablehnen(Ablehnungscode.A07);
            case NORMAL, ABWEISEN, WIDERSPRUCH -> new Antwortmodus.Normal();
          };
      return new Verhalten(
          antworten == Antworten.ABWEISEN ? Aperakmodus.ABWEISEN : Aperakmodus.NORMAL,
          modus,
          antworten == Antworten.WIDERSPRUCH
              ? Altlieferantmodus.WIDERSPRECHEN
              : Altlieferantmodus.ZUSTIMMEN);
    }

    private static Datei zustimmung(Testkennungen kennungen, MaloId malo) {
      var utilmd =
          new Utilmd(
              new Nachrichtenkopf("Z1", Nachrichtenkennung.UTILMD),
              "E02",
              "DZ1",
              Pruefumgebung.JETZT,
              WIR,
              NETZBETREIBER,
              List.of(
                  new Utilmd.Vorgang(
                      "VZ1",
                      new Pruefidentifikator(55011),
                      Optional.empty(),
                      Optional.empty(),
                      Optional.empty(),
                      Optional.empty(),
                      Optional.empty(),
                      Optional.empty(),
                      List.of(new Utilmd.Antwortstatus("A36", "E_0624")),
                      Optional.empty(),
                      List.of(malo),
                      List.of(),
                      Optional.of("NB1"),
                      List.of(),
                      List.of())));
      return new Datei(
          "zustimmung.txt",
          new Testinterchange(kennungen, Pruefumgebung.JETZT).bytes(WIR, NETZBETREIBER, utilmd));
    }
  }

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
}
