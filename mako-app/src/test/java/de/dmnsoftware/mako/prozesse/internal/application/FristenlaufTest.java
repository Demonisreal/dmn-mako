package de.dmnsoftware.mako.prozesse.internal.application;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.FristAbgelaufen;
import de.dmnsoftware.mako.prozesse.api.FristLaeuftAb;
import de.dmnsoftware.mako.prozesse.api.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.api.Prioritaet;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsanfrage;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FristenlaufTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");

  private final Prozessfakes fakes = new Prozessfakes(JETZT);
  private final SimpleMeterRegistry messwerte = new SimpleMeterRegistry();

  @Test
  void abgelaufeneVersandfristMeldetKlaerungUndEigenePflicht() {
    var vorgang = anlegen();
    var frist = fakes.fristen.zeile(vorgang, Fristart.VERSAND);

    var bearbeitet = bearbeite(frist.id(), JETZT.plus(Duration.ofMinutes(16)));

    assertThat(bearbeitet).isTrue();
    assertThat(fakes.alle(FristAbgelaufen.class))
        .singleElement()
        .satisfies(abgelaufen -> {
          assertThat(abgelaufen.mandant()).isEqualTo(MANDANT);
          assertThat(abgelaufen.vorgang()).isEqualTo(vorgang);
          assertThat(abgelaufen.art()).isEqualTo(de.dmnsoftware.mako.prozesse.api.Fristart.VERSAND);
          assertThat(abgelaufen.eigenePflicht()).isTrue();
          assertThat(abgelaufen.faelligUm()).isEqualTo(JETZT.plus(Duration.ofMinutes(15)));
        });
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .singleElement()
        .satisfies(klaerung -> {
          assertThat(klaerung.grund()).isEqualTo(Klaerungsgrund.VERSAND_HAENGT);
          assertThat(klaerung.prioritaet()).isEqualTo(Prioritaet.HOCH);
        });
    assertThat(fakes.vorgaenge.laden(vorgang).orElseThrow().fristen())
        .containsEntry(Fristart.VERSAND, Friststand.ABGELAUFEN);
  }

  @Test
  void genauZurFaelligkeitPassiertNichts() {
    var vorgang = anlegen();
    var frist = fakes.fristen.zeile(vorgang, Fristart.VERSAND);

    assertThat(bearbeite(frist.id(), frist.faelligUm().orElseThrow())).isFalse();
    assertThat(fakes.alle(FristAbgelaufen.class)).isEmpty();
    assertThat(fakes.alle(FristLaeuftAb.class)).isEmpty();
  }

  @Test
  void gesperrteFristWirdUebersprungen() {
    var vorgang = anlegen();
    var frist = fakes.fristen.zeile(vorgang, Fristart.VERSAND);
    fakes.fristen.gesperrt.add(frist.id());

    assertThat(bearbeite(frist.id(), JETZT.plus(Duration.ofHours(1)))).isFalse();
    assertThat(fakes.alle(FristAbgelaufen.class)).isEmpty();
  }

  @Test
  void erinnerungKommtEinmalVorDerFaelligkeit() {
    var vorgang = UUID.randomUUID();
    var frist = UUID.randomUUID();
    fakes.vorgaenge.prozesse.put(vorgang, lieferende(vorgang));
    fakes.fristen.zeilen.put(
        frist,
        new Fristzeile(
            frist,
            vorgang,
            Fristart.ANTWORT_LFA,
            false,
            Optional.of(JETZT.plus(Duration.ofHours(1))),
            Optional.of(JETZT)));

    assertThat(bearbeite(frist, JETZT.plusSeconds(1))).isTrue();
    assertThat(bearbeite(frist, JETZT.plusSeconds(2))).isFalse();

    assertThat(fakes.alle(FristLaeuftAb.class))
        .singleElement()
        .satisfies(erinnerung -> {
          assertThat(erinnerung.eigenePflicht()).isTrue();
          assertThat(erinnerung.art())
              .isEqualTo(de.dmnsoftware.mako.prozesse.api.Fristart.ANTWORT_LFA);
        });
  }

  @Test
  void fremdeFristIstKeineEigenePflicht() {
    var vorgang = anlegen();
    var frist = UUID.randomUUID();
    fakes.fristen.zeilen.put(
        frist,
        new Fristzeile(
            frist, vorgang, Fristart.APERAK, false, Optional.of(JETZT), Optional.empty()));

    bearbeite(frist, JETZT.plusSeconds(1));

    assertThat(fakes.alle(FristAbgelaufen.class))
        .singleElement()
        .satisfies(abgelaufen -> assertThat(abgelaufen.eigenePflicht()).isFalse());
  }

  @Test
  void laufBindetDenMandantenJeFrist() {
    var vorgang = anlegen();
    var frist = fakes.fristen.zeile(vorgang, Fristart.VERSAND);
    List<String> gebunden = new ArrayList<>();
    Fristensuche suche =
        new Fristensuche() {
          @Override
          public List<Treffer> faellig(Instant jetzt, int hoechstens) {
            return List.of(new Treffer(frist.id(), MANDANT));
          }

          @Override
          public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
            gebunden.add(Mandantenkontext.aktueller().orElse("-"));
            return List.of();
          }
        };
    fakes.uhr = Clock.fixed(JETZT.plus(Duration.ofHours(1)), ZoneOffset.UTC);

    var lauf = new Fristenlauf(suche, fakes.fristBearbeiten(), fakes.uhr, messwerte);

    assertThat(lauf.durchlaufen()).isEqualTo(1);
    assertThat(gebunden).containsExactly("-");
    assertThat(fakes.alle(FristAbgelaufen.class)).singleElement();
  }

  @Test
  void laufZaehltNurBearbeiteteFristenUndErinnerungen() {
    var offen = fakes.fristen.zeile(anlegen(), Fristart.VERSAND);
    var vorgang = UUID.randomUUID();
    var erinnern = UUID.randomUUID();
    fakes.vorgaenge.prozesse.put(vorgang, lieferende(vorgang));
    fakes.fristen.zeilen.put(
        erinnern,
        new Fristzeile(
            erinnern,
            vorgang,
            Fristart.ANTWORT_LFA,
            false,
            Optional.of(JETZT.plus(Duration.ofHours(1))),
            Optional.of(JETZT)));
    Fristensuche suche =
        new Fristensuche() {
          @Override
          public List<Treffer> faellig(Instant jetzt, int hoechstens) {
            return List.of(new Treffer(offen.id(), MANDANT));
          }

          @Override
          public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
            return List.of(
                new Treffer(erinnern, MANDANT),
                new Treffer(offen.id(), MANDANT),
                new Treffer(offen.id(), MANDANT));
          }
        };
    fakes.uhr = Clock.fixed(JETZT.plusSeconds(1), ZoneOffset.UTC);

    var lauf = new Fristenlauf(suche, fakes.fristBearbeiten(), fakes.uhr, messwerte);

    assertThat(lauf.durchlaufen()).isEqualTo(1);
    assertThat(fakes.alle(FristAbgelaufen.class)).isEmpty();
    assertThat(fakes.alle(FristLaeuftAb.class)).singleElement();
  }

  @Test
  void scheiterndeFristHaeltDieUebrigenNichtAuf() {
    var gift = UUID.randomUUID();
    fakes.fristen.zeilen.put(
        gift,
        new Fristzeile(
            gift,
            UUID.randomUUID(),
            Fristart.VERSAND,
            false,
            Optional.of(JETZT),
            Optional.empty()));
    var faellig = fakes.fristen.zeile(anlegen(), Fristart.VERSAND);
    Fristensuche suche =
        new Fristensuche() {
          @Override
          public List<Treffer> faellig(Instant jetzt, int hoechstens) {
            return List.of(new Treffer(gift, MANDANT), new Treffer(faellig.id(), MANDANT));
          }

          @Override
          public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
            return List.of();
          }
        };
    fakes.uhr = Clock.fixed(JETZT.plus(Duration.ofHours(1)), ZoneOffset.UTC);

    var lauf = new Fristenlauf(suche, fakes.fristBearbeiten(), fakes.uhr, messwerte);

    assertThat(lauf.durchlaufen()).isEqualTo(1);
    assertThat(fakes.alle(FristAbgelaufen.class))
        .singleElement()
        .satisfies(abgelaufen -> assertThat(abgelaufen.frist()).isEqualTo(faellig.id()));
    assertThat(messwerte.counter("mako.fristen.fehler").count()).isEqualTo(1);
  }

  @Test
  void scheiterndeFristKommtMitWachsendemAbstandWieder() {
    var gift = giftfrist();
    var lauf = lauf(new Fristensuche.Treffer(gift.id(), MANDANT, 2));

    lauf.durchlaufen();

    assertThat(fakes.fristen.zurueckgestellt)
        .containsEntry(
            gift.id(),
            new Prozessfakes.Fristspeicher.Zurueckgestellt(
                3, Optional.of(JETZT.plus(Duration.ofHours(1)).plus(Duration.ofMinutes(4)))));
    assertThat(fakes.alle(VorgangInKlaerung.class)).isEmpty();
  }

  @Test
  void nachFuenfFehlversuchenWirdDieFristGeparktUndGeklaert() {
    var gift = giftfrist();
    var lauf = lauf(new Fristensuche.Treffer(gift.id(), MANDANT, 4));

    lauf.durchlaufen();

    assertThat(fakes.fristen.zurueckgestellt)
        .containsEntry(
            gift.id(), new Prozessfakes.Fristspeicher.Zurueckgestellt(5, Optional.empty()));
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .singleElement()
        .satisfies(klaerung -> {
          assertThat(klaerung.vorgang()).isEqualTo(gift.vorgang());
          assertThat(klaerung.grund()).isEqualTo(Klaerungsgrund.FRIST_NICHT_BEARBEITBAR);
          assertThat(klaerung.prioritaet()).isEqualTo(Prioritaet.HOCH);
          assertThat(klaerung.code()).contains("VERSAND");
        });
  }

  @Test
  void konfliktMitEinerNachrichtWirdWiederholt() {
    var faellig = fakes.fristen.zeile(anlegen(), Fristart.VERSAND);
    fakes.fristen.konflikte = 2;
    Fristensuche suche =
        new Fristensuche() {
          @Override
          public List<Treffer> faellig(Instant jetzt, int hoechstens) {
            return List.of(new Treffer(faellig.id(), MANDANT));
          }

          @Override
          public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
            return List.of();
          }
        };
    fakes.uhr = Clock.fixed(JETZT.plus(Duration.ofHours(1)), ZoneOffset.UTC);

    var lauf = new Fristenlauf(suche, fakes.fristBearbeiten(), fakes.uhr, messwerte);

    assertThat(lauf.durchlaufen()).isEqualTo(1);
    assertThat(messwerte.counter("mako.fristen.fehler").count()).isZero();
  }

  @Test
  void ueberlappendeBelieferungWirdKlaerfallStattFehler() {
    var vorgang = anlegen();
    var prozess = fakes.vorgaenge.laden(vorgang).orElseThrow();
    fakes.belieferungen.anlegen(
        prozess.kopf().marktlokation().id(), "K0", LocalDate.of(2025, 1, 1), Optional.empty());

    fakes
        .fuehrung()
        .ausfuehren(
            prozess,
            List.of(new Aktion.BelieferungAnlegen(LocalDate.of(2026, 12, 1))),
            Optional.empty(),
            JETZT);

    assertThat(fakes.belieferungen.belieferungen).hasSize(1);
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .singleElement()
        .satisfies(klaerung ->
            assertThat(klaerung.grund()).isEqualTo(Klaerungsgrund.BELIEFERUNG_UEBERLAPPT));
  }

  private Fristzeile giftfrist() {
    var gift =
        new Fristzeile(
            UUID.randomUUID(),
            UUID.randomUUID(),
            Fristart.VERSAND,
            false,
            Optional.of(JETZT),
            Optional.empty());
    fakes.fristen.zeilen.put(gift.id(), gift);
    return gift;
  }

  private Fristenlauf lauf(Fristensuche.Treffer treffer) {
    Fristensuche suche =
        new Fristensuche() {
          @Override
          public List<Treffer> faellig(Instant jetzt, int hoechstens) {
            return List.of(treffer);
          }

          @Override
          public List<Treffer> zuErinnern(Instant jetzt, int hoechstens) {
            return List.of();
          }
        };
    fakes.uhr = Clock.fixed(JETZT.plus(Duration.ofHours(1)), ZoneOffset.UTC);
    return new Fristenlauf(suche, fakes.fristBearbeiten(), fakes.uhr, messwerte);
  }

  private UUID anlegen() {
    return Mandantenkontext.mit(
        MANDANT,
        () ->
            fakes.lieferbeginnAnlegen().anlegen(anmeldung(neueMalo(), LocalDate.of(2026, 12, 1))));
  }

  private boolean bearbeite(UUID frist, Instant jetzt) {
    return Mandantenkontext.mit(MANDANT, () -> fakes.fristBearbeiten().bearbeite(frist, jetzt));
  }

  private Prozess lieferende(UUID vorgang) {
    var marktlokation = fakes.marktlokationen.anlegen(neueMalo().id(), "9900000000029");
    var anfrage =
        new Beendigungsanfrage(
            JETZT,
            LocalDate.of(2026, 11, 23),
            LocalDate.of(2026, 12, 1),
            Optional.empty(),
            Messtechnik.UNBEKANNT);
    var eroeffnung = Lieferende.eroeffnen(anfrage, fakes.rechner);
    return new Prozess.Ende(
        new Vorgangskopf(
            vorgang,
            MANDANT,
            Vorgangsart.LIEFERENDE,
            marktlokation,
            "9900000000029",
            "V1",
            JETZT,
            Optional.empty(),
            Optional.empty()),
        eroeffnung.vorgang());
  }
}
