package de.dmnsoftware.simulator.netzbetreiber;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beschaedigt;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Bestaetigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Endantwort;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Widerspruch;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Zustimmung;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class NetzbetreiberEigenschaftenTest {

  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  private static final Testkennungen KENNUNGEN = new Testkennungen(77);

  private static final String NETZBETREIBER = KENNUNGEN.codenummer().id();

  private static final String LFN = KENNUNGEN.codenummer().id();

  private static final String LFA = KENNUNGEN.codenummer().id();

  private static final String MALO = KENNUNGEN.malo().id();

  enum Hindernis {
    KEINES,
    STILLGELEGT,
    OHNE_ERMAECHTIGUNG
  }

  sealed interface Ereignis {}

  record Takt(Duration nach) implements Ereignis {}

  record AntwortDesAltlieferanten(boolean zustimmung, String code, Duration nach)
      implements Ereignis {}

  record Ablauf(
      Instant uebertragungszeitpunkt,
      int beginnNachTagen,
      Optional<Integer> zugeordnetSeitTagen,
      boolean altlieferantIstNeu,
      Hindernis hindernis,
      Aperakmodus aperak,
      Antwortmodus modus,
      List<Ereignis> ereignisse) {}

  record Verlauf(Anmeldung anmeldung, Netzgebiet gebiet, List<Antwort> antworten) {

    Stream<Endantwort> endantworten() {
      return antworten.stream()
          .flatMap(antwort ->
              switch (antwort) {
                case Endantwort endantwort -> Stream.of(endantwort);
                case Beschaedigt(var endantwort, _) -> Stream.of(endantwort);
                default -> Stream.empty();
              });
    }

    boolean bestaetigt() {
      return endantworten().anyMatch(Bestaetigung.class::isInstance);
    }

    boolean altlieferantAngefragt() {
      return antworten.stream().anyMatch(Beendigungsanfrage.class::isInstance);
    }
  }

  @Property
  void jedeAnmeldungEndetMitGenauEinerEndantwort(@ForAll("ablaeufe") Ablauf ablauf) {
    var verlauf = durchspielen(ablauf);

    assertThat(verlauf.endantworten())
        .singleElement()
        .satisfies(endantwort -> assertThat(endantwort.anmeldung()).isEqualTo(verlauf.anmeldung()));
  }

  @Property
  void derAltlieferantWirdGenauBeiBestaetigungBeendet(@ForAll("ablaeufe") Ablauf ablauf) {
    var verlauf = durchspielen(ablauf);
    var beendigungen =
        verlauf.antworten().stream()
            .filter(Beendigung.class::isInstance)
            .map(Beendigung.class::cast)
            .toList();

    if (verlauf.bestaetigt() && verlauf.altlieferantAngefragt()) {
      assertThat(beendigungen)
          .singleElement()
          .satisfies(beendigung -> {
            assertThat(beendigung.malo()).isEqualTo(MALO);
            assertThat(beendigung.zuordnungsende())
                .isEqualTo(verlauf.anmeldung().zuordnungsbeginn());
          });
    } else {
      assertThat(beendigungen).isEmpty();
    }
  }

  @Property
  void dieZuordnungFolgtDerEndantwort(@ForAll("ablaeufe") Ablauf ablauf) {
    var verlauf = durchspielen(ablauf);
    var zuordnung = verlauf.gebiet().marktlokation(MALO).orElseThrow().zuordnung();

    if (verlauf.bestaetigt()) {
      assertThat(zuordnung).contains(new Zuordnung(LFN, verlauf.anmeldung().zuordnungsbeginn()));
    } else {
      assertThat(zuordnung).isEqualTo(zuordnungVorher(ablauf));
    }
  }

  @Property
  void antwortenGehenNurAnNeuenOderAltenLieferanten(@ForAll("ablaeufe") Ablauf ablauf) {
    assertThat(durchspielen(ablauf).antworten())
        .extracting(Antwort::empfaenger)
        .allSatisfy(empfaenger -> assertThat(empfaenger).isIn(LFN, LFA));
  }

  @Provide
  Arbitrary<Ablauf> ablaeufe() {
    var zeitpunkte =
        Arbitraries.longs()
            .between(
                Instant.parse("2025-01-02T00:00:00Z").getEpochSecond(),
                Instant.parse("2027-12-15T00:00:00Z").getEpochSecond())
            .map(Instant::ofEpochSecond);
    var modi =
        Arbitraries.oneOf(
            Arbitraries.just(new Normal()),
            Arbitraries.integers()
                .between(0, 300)
                .map(minuten -> new Verspaetet(Duration.ofMinutes(minuten))),
            Arbitraries.of(Ablehnungscode.class).map(Ablehnen::new),
            Arbitraries.of(Kaputtart.class).map(Kaputt::new));
    return Combinators.combine(
            zeitpunkte,
            Arbitraries.integers().between(-3, 40),
            Arbitraries.integers().between(-400, 40).optional(),
            Arbitraries.of(true, false),
            Arbitraries.of(Hindernis.class),
            Arbitraries.of(Aperakmodus.NORMAL, Aperakmodus.SCHWEIGEN),
            modi,
            ereignisse().list().ofMaxSize(6))
        .as(Ablauf::new);
  }

  private Arbitrary<Ereignis> ereignisse() {
    Arbitrary<Ereignis> takte =
        Arbitraries.integers()
            .between(0, 4 * 24 * 60)
            .map(minuten -> new Takt(Duration.ofMinutes(minuten)));
    Arbitrary<Ereignis> antworten =
        Combinators.combine(
                Arbitraries.of(true, false),
                Arbitraries.of("A30", "A34", "A35", "A36", "A43"),
                Arbitraries.integers().between(0, 2 * 24 * 60).map(Duration::ofMinutes))
            .as(AntwortDesAltlieferanten::new);
    return Arbitraries.oneOf(takte, antworten);
  }

  private static Verlauf durchspielen(Ablauf ablauf) {
    var uez = ablauf.uebertragungszeitpunkt();
    var gebiet =
        new Netzgebiet(
            NETZBETREIBER,
            List.of(
                new Marktlokation(
                    MALO, zuordnungVorher(ablauf), ablauf.hindernis() != Hindernis.STILLGELEGT)),
            ablauf.hindernis() == Hindernis.OHNE_ERMAECHTIGUNG ? Set.of(LFN) : Set.of());
    var nummern = new AtomicInteger();
    var nb =
        new Netzbetreiber(
            gebiet,
            KALENDER,
            new Verhalten(ablauf.aperak(), ablauf.modus(), Altlieferantmodus.SCHWEIGEN),
            () -> "NB" + nummern.incrementAndGet());
    var anmeldung =
        new Anmeldung(
            "V1", MALO, KALENDER.kalendertag(uez).plusDays(ablauf.beginnNachTagen()), LFN, uez);

    var antworten = new ArrayList<>(nb.verarbeite(anmeldung));
    for (var ereignis : ablauf.ereignisse()) {
      switch (ereignis) {
        case Takt(var nach) -> antworten.addAll(nb.tick(uez.plus(nach)));
        case AntwortDesAltlieferanten(var zustimmung, var code, var nach) -> {
          var anfrage =
              antworten.stream()
                  .filter(Beendigungsanfrage.class::isInstance)
                  .map(antwort -> ((Beendigungsanfrage) antwort).vorgangsnummer())
                  .findFirst()
                  .orElse("UNBEKANNT");
          var eingang = uez.plus(nach);
          antworten.addAll(
              nb.verarbeite(
                  zustimmung
                      ? new Zustimmung(anfrage, code, eingang)
                      : new Widerspruch(anfrage, code, eingang)));
        }
      }
    }
    antworten.addAll(nb.tick(uez.plus(Duration.ofDays(10))));
    return new Verlauf(anmeldung, gebiet, antworten);
  }

  private static Optional<Zuordnung> zuordnungVorher(Ablauf ablauf) {
    LocalDate uebertragungstag = KALENDER.kalendertag(ablauf.uebertragungszeitpunkt());
    return ablauf
        .zugeordnetSeitTagen()
        .map(tage ->
            new Zuordnung(
                ablauf.altlieferantIstNeu() ? LFN : LFA, uebertragungstag.plusDays(tage)));
  }
}
