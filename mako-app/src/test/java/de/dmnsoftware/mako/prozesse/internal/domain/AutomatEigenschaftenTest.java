package de.dmnsoftware.mako.prozesse.internal.domain;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.NICHT_BERECHENBAR;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.OFFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANMELDUNG_ABGELEHNT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.UNERWARTETE_NACHRICHT;
import static java.util.stream.Collectors.toCollection;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginn;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsanfrage;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungBeenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristAufheben;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristErledigen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangWiedereroeffnen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Verboten;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.GenerationMode;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class AutomatEigenschaftenTest {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  private static final Fristenrechner RECHNER = new Fristenrechner(Werktagsdateien.laden());

  private static final LocalDate BEGINN = LocalDate.of(2026, 11, 25);

  private static final Instant ANGELEGT_UM = Instant.parse("2026-11-23T08:00:00Z");

  private static final Beendigungsanfrage ANFRAGE =
      new Beendigungsanfrage(
          Instant.parse("2026-11-23T14:00:00Z"),
          LocalDate.of(2026, 11, 23),
          BEGINN,
          Optional.empty(),
          Messtechnik.IMS);

  record Szenario(Beendigungsanfrage anfrage, List<Lieferendeereignis> folge) {}

  record Lauf<S extends Enum<S>>(
      List<Vorgangsschritt<S, ?>> schritte,
      List<Map<Fristart, Friststand>> fristenVorher,
      S ende) {}

  @Property
  void lieferbeginnVerlaesstKeinenEndzustand(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> folge) {
    for (var schritt : lieferbeginn(folge).schritte()) {
      if (schritt.von().abgeschlossen()) {
        assertThat(schritt.nach()).isEqualTo(schritt.von());
      }
    }
  }

  @Property
  void lieferendeVerlaesstEinenEndzustandNurBeiUebergangenemWiderspruch(
      @ForAll("lieferendeszenarien") Szenario szenario) {
    for (var schritt : lieferende(szenario).schritte()) {
      var wiedereroeffnet = schritt.aktionen().contains(new VorgangWiedereroeffnen());
      if (schritt.von().abgeschlossen() && schritt.nach() != schritt.von()) {
        assertThat(schritt.von()).isEqualTo(Lieferendestatus.BELIEFERUNG_BLEIBT);
        assertThat(schritt.nach()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
        assertThat(wiedereroeffnet).isTrue();
      } else {
        assertThat(wiedereroeffnet).isFalse();
      }
    }
  }

  @Property
  void verbotenAendertNieDenZustand(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> beginn,
      @ForAll("lieferendeszenarien") Szenario ende) {
    var schritte = new ArrayList<Vorgangsschritt<?, ?>>(lieferbeginn(beginn).schritte());
    schritte.addAll(lieferende(ende).schritte());

    for (var schritt : schritte) {
      if (schritt.uebergang() instanceof Verboten) {
        assertThat(schritt.nach()).isEqualTo(schritt.von());
        assertThat(schritt.aktionen()).containsExactly(new KlaerungMelden(UNERWARTETE_NACHRICHT));
      }
    }
  }

  @Property
  void jedesEreignisErgibtGenauEinenSchrittMitLueckenloserNummer(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> beginn,
      @ForAll("lieferendeszenarien") Szenario ende) {
    assertThat(lieferbeginn(beginn).schritte())
        .extracting(Vorgangsschritt::nummer)
        .containsExactlyElementsOf(nummern(beginn.size()));
    assertThat(lieferende(ende).schritte())
        .extracting(Vorgangsschritt::nummer)
        .containsExactlyElementsOf(nummern(ende.folge().size()));
  }

  @Property
  void imEndzustandIstKeineFristMehrOffen(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> beginn,
      @ForAll("lieferendeszenarien") Szenario ende) {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    for (var ereignis : beginn) {
      vorgang.anwenden(ereignis, RECHNER);
      if (vorgang.status().abgeschlossen()) {
        assertThat(offene(vorgang.fristen())).isEmpty();
      }
    }
    var lieferende = Lieferende.eroeffnen(ende.anfrage(), RECHNER).vorgang();
    for (var ereignis : ende.folge()) {
      lieferende.anwenden(ereignis, RECHNER);
      if (lieferende.status().abgeschlossen()) {
        assertThat(offene(lieferende.fristen())).isEmpty();
      }
    }
  }

  @Property
  void offenerVorgangHatEineOffeneOderAbgelaufeneFrist(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> beginn,
      @ForAll("lieferendeszenarien") Szenario ende) {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    for (var ereignis : beginn) {
      vorgang.anwenden(ereignis, RECHNER);
      if (!vorgang.status().abgeschlossen()) {
        assertThat(wartend(vorgang.fristen()))
            .as("%s nach %s", vorgang.status(), beginn)
            .isNotEmpty();
      }
    }
    var lieferende = Lieferende.eroeffnen(ende.anfrage(), RECHNER).vorgang();
    for (var ereignis : ende.folge()) {
      lieferende.anwenden(ereignis, RECHNER);
      if (!lieferende.status().abgeschlossen()) {
        assertThat(wartend(lieferende.fristen()))
            .as("%s nach %s", lieferende.status(), ende)
            .isNotEmpty();
      }
    }
  }

  @Property
  void fristaktionenBetreffenNurFristenImPassendenStand(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> beginn,
      @ForAll("lieferendeszenarien") Szenario ende) {
    pruefeFristaktionen(lieferbeginn(beginn));
    pruefeFristaktionen(lieferende(ende));
  }

  @Property
  void belieferungBeginntGenauMitDerZuordnungUndHoechstensEinmal(
      @ForAll("lieferbeginnfolgen") List<Lieferbeginnereignis> folge) {
    var schritte = lieferbeginn(folge).schritte();

    for (var schritt : schritte) {
      var zugeordnet =
          schritt.von() != Lieferbeginnstatus.ZUGEORDNET
              && schritt.nach() == Lieferbeginnstatus.ZUGEORDNET;
      assertThat(enthaelt(schritt.aktionen(), BelieferungAnlegen.class)).isEqualTo(zugeordnet);
    }
    assertThat(anzahl(schritte, BelieferungAnlegen.class)).isLessThanOrEqualTo(1);
  }

  @Property
  void belieferungEndetGenauMitDerAnkuendigungUndHoechstensEinmal(
      @ForAll("lieferendeszenarien") Szenario szenario) {
    var schritte = lieferende(szenario).schritte();

    for (var schritt : schritte) {
      var angekuendigt =
          schritt.von() != Lieferendestatus.ENDE_ANGEKUENDIGT
              && schritt.nach() == Lieferendestatus.ENDE_ANGEKUENDIGT;
      assertThat(enthaelt(schritt.aktionen(), BelieferungBeenden.class)).isEqualTo(angekuendigt);
    }
    assertThat(anzahl(schritte, BelieferungBeenden.class)).isLessThanOrEqualTo(1);
  }

  @Property(generation = GenerationMode.EXHAUSTIVE)
  void bestaetigungFuehrtInJederReihenfolgeZurZuordnung(
      @ForAll("bestaetigungen") List<Lieferbeginnereignis> folge) {
    var lauf = lieferbeginn(folge);

    assertThat(lauf.ende()).isEqualTo(Lieferbeginnstatus.ZUGEORDNET);
    assertThat(lauf.schritte()).noneMatch(schritt -> schritt.uebergang() instanceof Verboten);
    assertThat(anzahl(lauf.schritte(), BelieferungAnlegen.class)).isOne();
    assertThat(offene(nachLauf(lauf))).isEmpty();
  }

  @Property(generation = GenerationMode.EXHAUSTIVE)
  void ablehnungFuehrtInJederReihenfolgeZurAblehnung(
      @ForAll("ablehnungen") List<Lieferbeginnereignis> folge) {
    var lauf = lieferbeginn(folge);

    assertThat(lauf.ende()).isEqualTo(Lieferbeginnstatus.ABGELEHNT);
    assertThat(lauf.schritte()).noneMatch(schritt -> schritt.uebergang() instanceof Verboten);
    assertThat(
            lauf.schritte().stream()
                .flatMap(schritt -> schritt.aktionen().stream())
                .filter(new KlaerungMelden(ANMELDUNG_ABGELEHNT)::equals))
        .hasSize(1);
    assertThat(offene(nachLauf(lauf))).isEmpty();
  }

  @Property(generation = GenerationMode.EXHAUSTIVE)
  void beendigungFuehrtInJederReihenfolgeZurAnkuendigung(
      @ForAll("beendigungen") List<Lieferendeereignis> folge) {
    var lauf = lieferende(new Szenario(ANFRAGE, folge));

    assertThat(lauf.ende()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(lauf.schritte()).noneMatch(schritt -> schritt.uebergang() instanceof Verboten);
    assertThat(anzahl(lauf.schritte(), BelieferungBeenden.class)).isOne();
    assertThat(offene(nachLauf(lauf))).containsExactly(Fristart.SCHLUSSWERT);
  }

  @Provide
  Arbitrary<List<Lieferbeginnereignis>> lieferbeginnfolgen() {
    return Arbitraries.<Lieferbeginnereignis>oneOf(
            zeitpunkte().map(Lieferbeginnereignis.Versendet::new),
            tage().map(Lieferbeginnereignis.Bestaetigt::new),
            Arbitraries.of(
                new Lieferbeginnereignis.Anerkannt(),
                new Lieferbeginnereignis.Abgewiesen(),
                new Lieferbeginnereignis.ExistierendeZuordnung(),
                new Lieferbeginnereignis.Abgelehnt(),
                new Lieferbeginnereignis.VersandfristAbgelaufen(),
                new Lieferbeginnereignis.AperakfristAbgelaufen(),
                new Lieferbeginnereignis.AntwortfristAbgelaufen()))
        .list()
        .ofMaxSize(15);
  }

  @Provide
  Arbitrary<Szenario> lieferendeszenarien() {
    return anfragen()
        .flatMap(anfrage ->
            Arbitraries.<Lieferendeereignis>oneOf(
                    zeitpunkte().map(Lieferendeereignis.AntwortVersendet::new),
                    Arbitraries.oneOf(Arbitraries.just(anfrage.zuordnungsbeginn()), tage())
                        .map(Lieferendeereignis.BeendigungEingegangen::new),
                    Arbitraries.of(
                        new Lieferendeereignis.Anerkannt(),
                        new Lieferendeereignis.AntwortAbgewiesen(),
                        new Lieferendeereignis.SchlusswertEingegangen(),
                        new Lieferendeereignis.AntwortfristAbgelaufen(),
                        new Lieferendeereignis.AperakfristAbgelaufen(),
                        new Lieferendeereignis.BeendigungsfristAbgelaufen(),
                        new Lieferendeereignis.SchlusswertfristAbgelaufen()))
                .list()
                .ofMaxSize(15)
                .map(folge -> new Szenario(anfrage, folge)));
  }

  @Provide
  Arbitrary<List<Lieferbeginnereignis>> bestaetigungen() {
    return Arbitraries.shuffle(
        new Lieferbeginnereignis.Versendet(Instant.parse("2026-11-23T08:01:00Z")),
        new Lieferbeginnereignis.Anerkannt(),
        new Lieferbeginnereignis.ExistierendeZuordnung(),
        new Lieferbeginnereignis.Bestaetigt(BEGINN));
  }

  @Provide
  Arbitrary<List<Lieferbeginnereignis>> ablehnungen() {
    return Arbitraries.shuffle(
        new Lieferbeginnereignis.Versendet(Instant.parse("2026-11-23T08:01:00Z")),
        new Lieferbeginnereignis.Anerkannt(),
        new Lieferbeginnereignis.ExistierendeZuordnung(),
        new Lieferbeginnereignis.Abgelehnt());
  }

  @Provide
  Arbitrary<List<Lieferendeereignis>> beendigungen() {
    return Arbitraries.shuffle(
        new Lieferendeereignis.AntwortVersendet(Instant.parse("2026-11-23T14:00:05Z")),
        new Lieferendeereignis.Anerkannt(),
        new Lieferendeereignis.BeendigungEingegangen(ANFRAGE.zuordnungsbeginn()));
  }

  private static Arbitrary<Beendigungsanfrage> anfragen() {
    return Combinators.combine(
            tage(),
            Arbitraries.longs().between(0, 40 * 3600),
            Arbitraries.integers().between(2, 30),
            Arbitraries.integers().between(-60, 60).optional(),
            Arbitraries.of(Messtechnik.class))
        .as((uet, sekunden, vorlauf, bindung, messtechnik) ->
            new Beendigungsanfrage(
                uet.atStartOfDay(BERLIN).toInstant().plusSeconds(sekunden),
                uet,
                uet.plusDays(vorlauf),
                bindung.map(tage -> uet.plusDays(vorlauf + tage)),
                messtechnik));
  }

  private static Arbitrary<Instant> zeitpunkte() {
    var von = Instant.parse("2025-01-01T00:00:00Z");
    return Arbitraries.longs()
        .between(0, Duration.between(von, Instant.parse("2027-12-31T23:00:00Z")).toSeconds())
        .map(von::plusSeconds);
  }

  private static Arbitrary<LocalDate> tage() {
    var von = LocalDate.of(2025, 1, 1);
    return Arbitraries.longs()
        .between(0, ChronoUnit.DAYS.between(von, LocalDate.of(2027, 12, 31)))
        .map(von::plusDays);
  }

  private static Lauf<Lieferbeginnstatus> lieferbeginn(List<Lieferbeginnereignis> folge) {
    var vorgang = Lieferbeginn.anlegen(BEGINN, ANGELEGT_UM, RECHNER).vorgang();
    return lauf(folge, vorgang::fristen, vorgang::anwenden, vorgang::status);
  }

  private static Lauf<Lieferendestatus> lieferende(Szenario szenario) {
    var vorgang = Lieferende.eroeffnen(szenario.anfrage(), RECHNER).vorgang();
    return lauf(szenario.folge(), vorgang::fristen, vorgang::anwenden, vorgang::status);
  }

  private static <S extends Enum<S>, E> Lauf<S> lauf(
      List<E> folge,
      Supplier<Map<Fristart, Friststand>> fristen,
      BiFunction<E, Fristenrechner, Vorgangsschritt<S, E>> anwenden,
      Supplier<S> status) {
    var schritte = new ArrayList<Vorgangsschritt<S, ?>>();
    var vorher = new ArrayList<Map<Fristart, Friststand>>();
    for (var ereignis : folge) {
      vorher.add(fristen.get());
      schritte.add(anwenden.apply(ereignis, RECHNER));
    }
    vorher.add(fristen.get());
    return new Lauf<>(schritte, vorher, status.get());
  }

  private static void pruefeFristaktionen(Lauf<?> lauf) {
    for (int i = 0; i < lauf.schritte().size(); i++) {
      var vorher = lauf.fristenVorher().get(i);
      for (var aktion : lauf.schritte().get(i).aktionen()) {
        switch (aktion) {
          case FristSetzen setzen -> assertThat(vorher).doesNotContainKey(setzen.art());
          case FristErledigen erledigen -> assertThat(offene(vorher)).contains(erledigen.art());
          case FristAufheben aufheben -> assertThat(offene(vorher)).contains(aufheben.art());
          default -> {}
        }
      }
    }
  }

  private static Map<Fristart, Friststand> nachLauf(Lauf<?> lauf) {
    return lauf.fristenVorher().getLast();
  }

  private static Set<Fristart> offene(Map<Fristart, Friststand> fristen) {
    return fristen.entrySet().stream()
        .filter(eintrag -> eintrag.getValue() == OFFEN || eintrag.getValue() == NICHT_BERECHENBAR)
        .map(Map.Entry::getKey)
        .collect(toCollection(() -> EnumSet.noneOf(Fristart.class)));
  }

  private static Set<Fristart> wartend(Map<Fristart, Friststand> fristen) {
    var wartend = offene(fristen);
    fristen.forEach((art, stand) -> {
      if (stand == Friststand.ABGELAUFEN) {
        wartend.add(art);
      }
    });
    return wartend;
  }

  private static boolean enthaelt(List<Aktion> aktionen, Class<? extends Aktion> art) {
    return aktionen.stream().anyMatch(art::isInstance);
  }

  private static long anzahl(
      List<? extends Vorgangsschritt<?, ?>> schritte, Class<? extends Aktion> art) {
    return schritte.stream()
        .flatMap(schritt -> schritt.aktionen().stream())
        .filter(art::isInstance)
        .count();
  }

  private static List<Integer> nummern(int anzahl) {
    return IntStream.rangeClosed(1, anzahl).boxed().toList();
  }
}
