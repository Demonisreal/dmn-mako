package de.dmnsoftware.mako.prozesse.internal.application;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.WIR;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.geprueft;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.mitternacht;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessumgebung;
import de.dmnsoftware.mako.prozesse.api.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.VorgangWiedereroeffnet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LieferantenwechselTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);

  private final Prozessfakes fakes = new Prozessfakes(JETZT);
  private final MaloId malo = neueMalo();

  @Test
  void anmeldungLegtVorgangMitVersandauftragUndFristAn() {
    var vorgang = anlegen();

    var prozess = (Prozess.Beginn) fakes.vorgaenge.laden(vorgang).orElseThrow();
    assertThat(prozess.automat().status()).isEqualTo(Lieferbeginnstatus.ANGELEGT);
    assertThat(prozess.kopf().mandant()).isEqualTo(MANDANT);
    assertThat(prozess.kopf().vorgangsnummer()).matches("V[0-9A-F]{20}");
    assertThat(fakes.alle(UtilmdZumVersand.class))
        .singleElement()
        .satisfies(auftrag -> {
          assertThat(auftrag.mandant()).isEqualTo(MANDANT);
          assertThat(auftrag.umschlag().empfaenger().id()).isEqualTo(NETZ.id());
          assertThat(auftrag.utilmd().vorgaenge().getFirst().vorgangsnummer())
              .isEqualTo(prozess.kopf().vorgangsnummer());
        });
    assertThat(fakes.vorgaenge.referenzen).containsValue(vorgang).hasSize(3);
    assertThat(fakes.alle(VorgangGestartet.class))
        .singleElement()
        .satisfies(gestartet -> {
          assertThat(gestartet.art()).isEqualTo(Vorgangsart.LIEFERBEGINN);
          assertThat(gestartet.malo()).isEqualTo(malo.id());
          assertThat(gestartet.zuordnungsbeginn()).isEqualTo(BEGINN);
        });
  }

  @Test
  void zweiteAnmeldungFuerDieselbeMarktlokationUndDenselbenBeginnIstAbgewiesen() {
    var vorgang = anlegen();

    assertThatThrownBy(this::anlegen)
        .isInstanceOfSatisfying(
            LieferbeginnAnlegen.OffeneAnmeldung.class,
            offen -> assertThat(offen.vorgang()).isEqualTo(vorgang));
  }

  @Test
  void bestaetigungOrdnetZuUndLegtBelieferungAn() {
    var vorgang = anlegen();

    verarbeiten(bestaetigung(vorgang, BEGINN));

    var prozess = (Prozess.Beginn) fakes.vorgaenge.laden(vorgang).orElseThrow();
    assertThat(prozess.automat().status()).isEqualTo(Lieferbeginnstatus.ZUGEORDNET);
    assertThat(fakes.belieferungen.belieferungen)
        .singleElement()
        .satisfies(belieferung -> assertThat(belieferung.beginn()).isEqualTo(BEGINN));
    assertThat(fakes.alle(VorgangAbgeschlossen.class))
        .singleElement()
        .satisfies(abgeschlossen ->
            assertThat(abgeschlossen.ergebnis()).isEqualTo(Vorgangsergebnis.ZUGEORDNET));
  }

  @Test
  void ablehnungEndetMitCodeUndKlaerung() {
    var vorgang = anlegen();
    var ablehnung =
        new Partnernachrichten(JETZT)
            .anmeldeablehnung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-2"),
                vorgangsnummer(vorgang),
                Partnernachrichten.Anlass.WECHSEL,
                new Partnernachrichten.Ablehnung.Einfach("A07"));

    verarbeiten(geprueft(MANDANT, ablehnung, NETZ, "NB-2", "55003", JETZT));

    assertThat(fakes.alle(VorgangAbgeschlossen.class))
        .singleElement()
        .satisfies(abgeschlossen -> {
          assertThat(abgeschlossen.ergebnis()).isEqualTo(Vorgangsergebnis.ABGELEHNT);
          assertThat(abgeschlossen.grundcode()).contains("A07");
        });
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .filteredOn(klaerung -> klaerung.grund() == Klaerungsgrund.ANMELDUNG_ABGELEHNT)
        .singleElement()
        .satisfies(klaerung ->
            assertThat(klaerung.abschluss())
                .contains(fakes.alle(VorgangAbgeschlossen.class).getFirst()));
  }

  @Test
  void dieselbeNachrichtZweimalWirktEinmal() {
    var vorgang = anlegen();
    var bestaetigung = bestaetigung(vorgang, BEGINN);

    verarbeiten(bestaetigung);
    verarbeiten(bestaetigung);

    assertThat(fakes.vorgaenge.schritte).hasSize(1);
  }

  @Test
  void antwortZuFremdemVorgangBleibtOhneWirkung() {
    anlegen();

    verarbeiten(
        geprueft(
            MANDANT,
            new Partnernachrichten(JETZT)
                .anmeldebestaetigung(
                    new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-9"),
                    "VUNBEKANNT",
                    malo,
                    mitternacht(BEGINN),
                    Partnernachrichten.Anlass.WECHSEL),
            NETZ,
            "NB-9",
            "55002",
            JETZT));

    assertThat(fakes.vorgaenge.schritte).isEmpty();
    assertThat(fakes.eingaenge.gelesen).isEmpty();
  }

  @Test
  void aperakAnerkenntUndWeistAb() {
    var anerkannt = anlegen();
    verarbeiten(aperak(anerkannt, "312"));

    assertThat(((Prozess.Beginn) fakes.vorgaenge.laden(anerkannt).orElseThrow()).automat().status())
        .isEqualTo(Lieferbeginnstatus.ANERKANNT);

    var zweite = neueMalo();
    var abgewiesen =
        Mandantenkontext.mit(
            MANDANT, () -> fakes.lieferbeginnAnlegen().anlegen(anmeldung(zweite, BEGINN)));
    verarbeiten(aperak(abgewiesen, "313"));

    assertThat(
            ((Prozess.Beginn) fakes.vorgaenge.laden(abgewiesen).orElseThrow()).automat().status())
        .isEqualTo(Lieferbeginnstatus.ABGEWIESEN);
    assertThat(fakes.alle(VorgangAbgeschlossen.class))
        .singleElement()
        .satisfies(abgeschlossen -> assertThat(abgeschlossen.grundcode()).contains("Z14"));
  }

  @Test
  void beendigungsanfrageEroeffnetLieferendeUndAntwortetSofort() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());

    verarbeiten(anfrage("NB-10", LocalDate.of(2026, 11, 23)));

    var prozess = (Prozess.Ende) fakes.vorgaenge.einziger();
    assertThat(prozess.automat().status()).isEqualTo(Lieferendestatus.ANTWORT_OFFEN);
    assertThat(prozess.automat().entscheidung())
        .isInstanceOf(Beendigungsentscheidung.Zustimmung.class);
    assertThat(prozess.kopf().gegenpartei()).isEqualTo(NETZ.id());
    assertThat(prozess.kopf().kundennummer()).contains("K1");
    assertThat(fakes.alle(UtilmdZumVersand.class))
        .singleElement()
        .satisfies(auftrag -> {
          var antwort = auftrag.utilmd().vorgaenge().getFirst();
          assertThat(antwort.pruefidentifikator().alsText()).isEqualTo("55011");
          assertThat(antwort.bezugsvorgang()).contains("NB-10");
        });
    assertThat(fakes.alle(VorgangGestartet.class))
        .singleElement()
        .satisfies(gestartet -> {
          assertThat(gestartet.art()).isEqualTo(Vorgangsart.LIEFERENDE);
          assertThat(gestartet.zuordnungsbeginn()).isEqualTo(BEGINN);
        });
  }

  @Test
  void wiederholteBeendigungsanfrageEroeffnetKeinenZweitenVorgang() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());

    verarbeiten(anfrage("NB-11", LocalDate.of(2026, 11, 23)));
    verarbeiten(anfrage("NB-11", LocalDate.of(2026, 11, 23)));

    assertThat(fakes.vorgaenge.prozesse).hasSize(1);
  }

  @Test
  void beendigungKuendigtDasEndeAnUndBeendetDieBelieferung() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());
    verarbeiten(anfrage("NB-12", LocalDate.of(2026, 11, 23)));
    var beendigung =
        new Partnernachrichten(JETZT)
            .beendigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-13"), malo, mitternacht(BEGINN));

    verarbeiten(geprueft(MANDANT, beendigung, NETZ, "NB-13", "55037", JETZT));

    var prozess = (Prozess.Ende) fakes.vorgaenge.einziger();
    assertThat(prozess.automat().status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(prozess.automat().zuordnungsende()).contains(BEGINN);
    assertThat(fakes.belieferungen.belieferungen)
        .singleElement()
        .satisfies(belieferung -> assertThat(belieferung.ende()).contains(BEGINN));
  }

  @Test
  void andereTypenBleibenUnbeachtet() {
    var geprueft =
        new NachrichtGeprueft(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            MANDANT,
            "MSCONS",
            LocalDate.of(2026, 10, 1),
            JETZT,
            List.of());

    verarbeiten(geprueft);

    assertThat(fakes.ereignisse).isEmpty();
  }

  @Test
  void versandStartetDieAperakfristUndWiederholungAendertNichts() {
    var vorgang = anlegen();
    var versendet =
        new NachrichtVersendet(
            auftrag(), MANDANT, UUID.randomUUID(), "MK1", "UTILMD_1.txt", JETZT.plusSeconds(60));

    Mandantenkontext.mit(MANDANT, () -> fakes.versandVerbuchen().versendet(versendet));
    Mandantenkontext.mit(MANDANT, () -> fakes.versandVerbuchen().versendet(versendet));

    var prozess = (Prozess.Beginn) fakes.vorgaenge.laden(vorgang).orElseThrow();
    assertThat(prozess.automat().status()).isEqualTo(Lieferbeginnstatus.GESENDET);
    assertThat(fakes.vorgaenge.schritte)
        .extracting(schritt -> schritt.schritt().uebergang().getClass().getSimpleName())
        .containsExactly("Weiter", "Selbst");
  }

  @Test
  void zurueckgewieseneContrlWeistDieAnmeldungAb() {
    var vorgang = anlegen();

    Mandantenkontext.mit(
        MANDANT, () -> fakes.versandVerbuchen().contrl(contrl(Contrl.Aktion.ZURUECKGEWIESEN)));

    assertThat(((Prozess.Beginn) fakes.vorgaenge.laden(vorgang).orElseThrow()).automat().status())
        .isEqualTo(Lieferbeginnstatus.ABGEWIESEN);
    assertThat(fakes.alle(VorgangAbgeschlossen.class))
        .singleElement()
        .satisfies(abgeschlossen -> {
          assertThat(abgeschlossen.ergebnis()).isEqualTo(Vorgangsergebnis.ABGEWIESEN);
          assertThat(abgeschlossen.grundcode()).contains("CONTRL");
        });
  }

  @Test
  void bestaetigendeContrlAendertNichts() {
    anlegen();

    Mandantenkontext.mit(
        MANDANT, () -> fakes.versandVerbuchen().contrl(contrl(Contrl.Aktion.BESTAETIGT)));

    assertThat(fakes.vorgaenge.schritte).isEmpty();
  }

  @Test
  void versandOhneBekanntenAuftragWirdIgnoriert() {
    anlegen();

    Mandantenkontext.mit(
        MANDANT,
        () ->
            fakes
                .versandVerbuchen()
                .versendet(
                    new NachrichtVersendet(
                        UUID.randomUUID(), MANDANT, UUID.randomUUID(), "MK9", "x.txt", JETZT)));

    assertThat(fakes.vorgaenge.schritte).isEmpty();
  }

  @Test
  void beendigungNachBleibenderBelieferungEroeffnetDenVorgangNeu() {
    var ende = widersprochen("NB-30");
    fakes
        .fuehrung()
        .anwenden(
            ende,
            new Lieferendeereignis.BeendigungsfristAbgelaufen(),
            Optional.empty(),
            Optional.empty(),
            JETZT);
    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.BELIEFERUNG_BLEIBT);

    verarbeiten(beendigung(NETZ, "NB-31"));

    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(fakes.alle(VorgangWiedereroeffnet.class))
        .singleElement()
        .satisfies(wieder -> assertThat(wieder.vorgang()).isEqualTo(ende.kopf().id()));
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .filteredOn(klaerung -> klaerung.grund() == Klaerungsgrund.WIDERSPRUCH_UEBERGANGEN)
        .hasSize(1);
  }

  @Test
  void beendigungVorDerAperakMeldetDenUebergangenenWiderspruchEinmal() {
    var ende = widersprochen("NB-32");

    verarbeiten(beendigung(NETZ, "NB-33"));
    verarbeiten(aperak(ende.kopf().id(), "312"));

    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .filteredOn(klaerung -> klaerung.grund() == Klaerungsgrund.WIDERSPRUCH_UEBERGANGEN)
        .hasSize(1);
    assertThat(fakes.alle(VorgangWiedereroeffnet.class)).isEmpty();
  }

  @Test
  void offenesLieferendeMitAnderemEndeWirdUnzulaessig() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());
    verarbeiten(anfrage("NB-35", LocalDate.of(2026, 11, 23)));
    var ende = (Prozess.Ende) fakes.vorgaenge.einziger();

    verarbeiten(beendigung(NETZ, "NB-36", BEGINN.plusDays(3)));

    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .extracting(VorgangInKlaerung::grund)
        .contains(Klaerungsgrund.ZUORDNUNGSENDE_UNZULAESSIG);
  }

  @Test
  void bleibendeBelieferungMitAnderemEndeBleibtLiegen() {
    var ende = widersprochen("NB-37");
    fakes
        .fuehrung()
        .anwenden(
            ende,
            new Lieferendeereignis.BeendigungsfristAbgelaufen(),
            Optional.empty(),
            Optional.empty(),
            JETZT);

    verarbeiten(beendigung(NETZ, "NB-38", BEGINN.plusDays(3)));

    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.BELIEFERUNG_BLEIBT);
    assertThat(fakes.alle(VorgangWiedereroeffnet.class)).isEmpty();
  }

  @Test
  void beendigungEinesAnderenNetzbetreibersBleibtLiegen() {
    var ende = widersprochen("NB-34");
    var schritte = fakes.vorgaenge.schritte.size();

    verarbeiten(beendigung(new Testkennungen(5).codenummer(), "X-1"));

    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.WIDERSPROCHEN);
    assertThat(fakes.vorgaenge.schritte).hasSize(schritte);
  }

  private Prozess.Ende widersprochen(String partnervorgang) {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(),
        "K1",
        LocalDate.of(2025, 1, 1),
        Optional.of(LocalDate.of(2027, 12, 31)));
    verarbeiten(anfrage(partnervorgang, LocalDate.of(2026, 11, 23)));
    var ende = (Prozess.Ende) fakes.vorgaenge.einziger();
    assertThat(ende.automat().entscheidung().code()).isEqualTo("A35");
    fakes
        .fuehrung()
        .anwenden(
            ende,
            new Lieferendeereignis.AntwortVersendet(JETZT),
            Optional.empty(),
            Optional.empty(),
            JETZT);
    assertThat(ende.automat().status()).isEqualTo(Lieferendestatus.WIDERSPROCHEN);
    return ende;
  }

  private NachrichtGeprueft beendigung(MarktpartnerId absender, String vorgangsnummer) {
    return beendigung(absender, vorgangsnummer, BEGINN);
  }

  private NachrichtGeprueft beendigung(
      MarktpartnerId absender, String vorgangsnummer, LocalDate ende) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(JETZT)
            .beendigung(
                new Partnernachrichten.Vorgangskopf(absender, WIR, vorgangsnummer),
                malo,
                mitternacht(ende)),
        absender,
        vorgangsnummer,
        "55037",
        JETZT);
  }

  private UUID auftrag() {
    return fakes.alle(UtilmdZumVersand.class).getFirst().auftrag();
  }

  private ContrlEmpfangen contrl(Contrl.Aktion aktion) {
    return new ContrlEmpfangen(UUID.randomUUID(), MANDANT, auftrag(), "MK1", aktion, JETZT);
  }

  private UUID anlegen() {
    return Mandantenkontext.mit(
        MANDANT, () -> fakes.lieferbeginnAnlegen().anlegen(anmeldung(malo, BEGINN)));
  }

  private void verarbeiten(NachrichtGeprueft geprueft) {
    Mandantenkontext.mit(MANDANT, () -> fakes.nachrichtVerarbeiten().verarbeiten(geprueft));
  }

  private String vorgangsnummer(UUID vorgang) {
    return fakes.vorgaenge.laden(vorgang).orElseThrow().kopf().vorgangsnummer();
  }

  @Test
  void bestaetigungMerktDieMessstelleZurMarktlokation() {
    var vorgang = anlegen();
    var melo = new Testkennungen(7).melo();
    var bestaetigung =
        new Partnernachrichten(JETZT)
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-1"),
                vorgangsnummer(vorgang),
                malo,
                mitternacht(BEGINN),
                Partnernachrichten.Anlass.WECHSEL);
    var segmente = new ArrayList<>(bestaetigung.segmente());
    var lokation =
        segmente.indexOf(new Segment("LOC", Datenelement.of("Z16"), Datenelement.of(malo.id())));
    segmente.add(
        lokation + 1, new Segment("LOC", Datenelement.of("Z17"), Datenelement.of(melo.id())));

    verarbeiten(bestaetigung(new Rohnachricht(bestaetigung.kopf(), segmente)));

    var marktlokation = fakes.vorgaenge.laden(vorgang).orElseThrow().kopf().marktlokation();
    assertThat(fakes.marktlokationen.melos).containsEntry(marktlokation.id(), Set.of(melo.id()));
  }

  private NachrichtGeprueft bestaetigung(UUID vorgang, LocalDate beginn) {
    return bestaetigung(
        new Partnernachrichten(JETZT)
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-1"),
                vorgangsnummer(vorgang),
                malo,
                mitternacht(beginn),
                Partnernachrichten.Anlass.WECHSEL));
  }

  private NachrichtGeprueft bestaetigung(Rohnachricht nachricht) {
    return geprueft(MANDANT, nachricht, NETZ, "NB-1", "55002", JETZT);
  }

  private NachrichtGeprueft anfrage(String vorgangsnummer, LocalDate uebertragungstag) {
    return geprueft(
        MANDANT,
        new Partnernachrichten(JETZT)
            .beendigungsanfrage(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, vorgangsnummer),
                malo,
                mitternacht(BEGINN),
                uebertragungstag,
                Partnernachrichten.Anlass.WECHSEL,
                Testnachrichten.KUNDE,
                new Testkennungen(3).codenummer()),
        NETZ,
        vorgangsnummer,
        "55010",
        JETZT);
  }

  private NachrichtGeprueft aperak(UUID vorgang, String dokumentenname) {
    var nummer = vorgangsnummer(vorgang);
    var fehler =
        dokumentenname.equals("312")
            ? List.<Aperak.Anwendungsfehler>of()
            : List.of(
                new Aperak.Anwendungsfehler("Z14", "1", "D1", Optional.of(nummer), List.of()));
    var aperak =
        new Aperak(
            new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
            dokumentenname,
            "AP" + nummer.substring(1, 10),
            JETZT,
            "MK1",
            JETZT,
            Optional.empty(),
            dokumentenname.equals("312") ? Optional.of(nummer) : Optional.empty(),
            NETZ,
            WIR,
            fehler);
    var bytes = new Testinterchange(new Testkennungen(9), JETZT).bytes(NETZ, WIR, aperak);
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var rohling = new Nachrichtensammler(leser).next();
      var id = UUID.randomUUID();
      Prozessumgebung.ROHLINGE.put(id, rohling);
      return new NachrichtGeprueft(
          UUID.randomUUID(),
          id,
          UUID.randomUUID(),
          MANDANT,
          "APERAK",
          LocalDate.of(2026, 10, 1),
          JETZT,
          List.of());
    }
  }
}
