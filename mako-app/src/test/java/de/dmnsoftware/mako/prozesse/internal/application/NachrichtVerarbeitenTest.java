package de.dmnsoftware.mako.prozesse.internal.application;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.WIR;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.geprueft;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.mitternacht;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessumgebung;
import de.dmnsoftware.mako.prozesse.api.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NachrichtVerarbeitenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);

  private final Prozessfakes fakes = new Prozessfakes(JETZT);
  private final MaloId malo = neueMalo();

  @Test
  void beendigungsanfrageVerweistAufUnsereVorgangsnummer() {
    beliefert();

    verarbeiten(anfrage("NB-20", LocalDate.of(2026, 11, 23)));

    var prozess = fakes.vorgaenge.einziger();
    assertThat(
            fakes.vorgaenge.zurReferenz(
                Referenzart.VORGANGSNUMMER_EIGEN, "", prozess.kopf().vorgangsnummer()))
        .contains(prozess.kopf().id());
  }

  @Test
  void beendigungsanfrageOhneKalenderjahrMeldetDieLuecke() {
    beliefert();

    verarbeiten(anfrage("NB-21", LocalDate.of(2027, 12, 30)));

    assertThat(fakes.alle(VorgangInKlaerung.class))
        .extracting(VorgangInKlaerung::grund)
        .containsExactly(Klaerungsgrund.KALENDERJAHR_FEHLT);
    assertThat(fakes.alle(UtilmdZumVersand.class)).hasSize(1);
    var vorgang = fakes.vorgaenge.einziger().kopf().id();
    assertThat(fakes.fristen.zeile(vorgang, Fristart.ANTWORT_LFA).faelligUm()).isEmpty();
  }

  @Test
  void dieselbeBeendigungZweimalWirktEinmal() {
    beliefert();
    verarbeiten(anfrage("NB-22", LocalDate.of(2026, 11, 23)));
    var beendigung =
        geprueft(
            MANDANT,
            new Partnernachrichten(JETZT)
                .beendigung(
                    new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-23"),
                    malo,
                    mitternacht(BEGINN)),
            NETZ,
            "NB-23",
            "55037",
            JETZT);

    verarbeiten(beendigung);
    verarbeiten(beendigung);

    assertThat(fakes.vorgaenge.schritte)
        .filteredOn(schritt ->
            schritt.schritt().ereignis() instanceof Lieferendeereignis.BeendigungEingegangen)
        .hasSize(1);
  }

  @Test
  void nurDerGepruefteVorgangEinerNachrichtZaehlt() {
    var erster = anlegen(malo);
    var zweiterMalo = neueMalo();
    var zweiter = anlegen(zweiterMalo);
    var utilmd =
        new Utilmd(
            new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
            "E01",
            "DB1",
            JETZT,
            NETZ,
            WIR,
            List.of(
                bestaetigung("NB-30", erster, malo), bestaetigung("NB-31", zweiter, zweiterMalo)));

    verarbeiten(
        eingang(
            utilmd,
            "UTILMD",
            List.of(new VerarbeitbarerGeschaeftsvorfall(2, Optional.of("NB-31"), "55002"))));

    assertThat(status(erster)).isEqualTo(Lieferbeginnstatus.GESENDET.name());
    assertThat(status(zweiter)).isEqualTo(Lieferbeginnstatus.ZUGEORDNET.name());
  }

  @Test
  void vorfallWirdUeberSeinePositionGewaehlt() {
    var erster = anlegen(malo);
    var zweiterMalo = neueMalo();
    var zweiter = anlegen(zweiterMalo);
    var utilmd =
        new Utilmd(
            new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
            "E01",
            "DB2",
            JETZT,
            NETZ,
            WIR,
            List.of(
                bestaetigung("NB-40", erster, malo), bestaetigung("NB-40", zweiter, zweiterMalo)));

    verarbeiten(
        eingang(
            utilmd,
            "UTILMD",
            List.of(new VerarbeitbarerGeschaeftsvorfall(2, Optional.of("NB-40"), "55002"))));

    assertThat(status(erster)).isEqualTo(Lieferbeginnstatus.GESENDET.name());
    assertThat(status(zweiter)).isEqualTo(Lieferbeginnstatus.ZUGEORDNET.name());
  }

  @Test
  void vorfallMitAndererNummerAnSeinerPositionWirdNichtVerarbeitet() {
    var vorgang = anlegen(malo);
    var utilmd =
        new Utilmd(
            new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
            "E01",
            "DB3",
            JETZT,
            NETZ,
            WIR,
            List.of(bestaetigung("NB-41", vorgang, malo)));

    assertThatIllegalStateException()
        .isThrownBy(() ->
            verarbeiten(
                eingang(
                    utilmd,
                    "UTILMD",
                    List.of(
                        new VerarbeitbarerGeschaeftsvorfall(1, Optional.of("NB-42"), "55002")))));
    assertThat(status(vorgang)).isEqualTo(Lieferbeginnstatus.GESENDET.name());
  }

  @Test
  void beendigungsanfrageEinesAnderenNetzbetreibersLegtKeinLieferendeAn() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), "9900000000037");
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());

    assertThatIllegalStateException()
        .isThrownBy(() -> verarbeiten(anfrage("NB-43", LocalDate.of(2026, 11, 23))));
    assertThat(fakes.vorgaenge.prozesse).isEmpty();
  }

  @Test
  void aperakFindetDenVorgangAuchUeberDieDokumentnummer() {
    var anerkannt = anlegen(malo);
    var abgewiesen = anlegen(neueMalo());

    verarbeiten(aperak("312", Optional.of(dokumentnummer(anerkannt)), List.of()));
    verarbeiten(
        aperak(
            "313",
            Optional.empty(),
            List.of(
                new Aperak.Anwendungsfehler(
                    "Z29", "1", dokumentnummer(abgewiesen), Optional.empty(), List.of()))));

    assertThat(status(anerkannt)).isEqualTo(Lieferbeginnstatus.ANERKANNT.name());
    assertThat(status(abgewiesen)).isEqualTo(Lieferbeginnstatus.ABGEWIESEN.name());
    assertThat(fakes.vorgaenge.schritte)
        .filteredOn(schritt -> schritt.vorgang().equals(abgewiesen))
        .last()
        .satisfies(schritt -> assertThat(schritt.details()).isEqualTo(Map.of("code", "Z29")));
  }

  @Test
  void abgewieseneBeendigungsantwortBleibtOffenUndWirdGeklaert() {
    beliefert();
    verarbeiten(anfrage("NB-24", LocalDate.of(2026, 11, 23)));
    var prozess = (Prozess.Ende) fakes.vorgaenge.einziger();

    verarbeiten(
        aperak(
            "313",
            Optional.empty(),
            List.of(
                new Aperak.Anwendungsfehler(
                    "Z29", "1", "D1", Optional.of(prozess.kopf().vorgangsnummer()), List.of()))));

    assertThat(prozess.automat().status()).isEqualTo(Lieferendestatus.ANTWORT_OFFEN);
    assertThat(prozess.automat().antwortQuittiert()).isTrue();
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .extracting(VorgangInKlaerung::grund)
        .containsExactly(Klaerungsgrund.ANTWORT_ABGEWIESEN);
  }

  private void beliefert() {
    var marktlokation = fakes.marktlokationen.anlegen(malo.id(), NETZ.id());
    fakes.belieferungen.anlegen(
        marktlokation.id(), "K1", LocalDate.of(2025, 1, 1), Optional.empty());
  }

  private UUID anlegen(MaloId lokation) {
    var vorgang =
        Mandantenkontext.mit(
            MANDANT, () -> fakes.lieferbeginnAnlegen().anlegen(anmeldung(lokation, BEGINN)));
    var prozess = fakes.vorgaenge.laden(vorgang).orElseThrow();
    fakes
        .fuehrung()
        .anwenden(
            prozess,
            new Lieferbeginnereignis.Versendet(JETZT),
            Optional.empty(),
            Optional.empty(),
            JETZT);
    return vorgang;
  }

  private String status(UUID vorgang) {
    return fakes.vorgaenge.laden(vorgang).orElseThrow().status();
  }

  private String dokumentnummer(UUID vorgang) {
    return fakes.alle(UtilmdZumVersand.class).stream()
        .filter(auftrag ->
            fakes
                .vorgaenge
                .zurReferenz(Referenzart.VERSANDAUFTRAG, "", auftrag.auftrag().toString())
                .equals(Optional.of(vorgang)))
        .findFirst()
        .orElseThrow()
        .utilmd()
        .dokumentennummer();
  }

  private Utilmd.Vorgang bestaetigung(String nummer, UUID vorgang, MaloId lokation) {
    return new Utilmd.Vorgang(
        nummer,
        new Pruefidentifikator(55002),
        Optional.of(mitternacht(BEGINN)),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.of(new Utilmd.Transaktionsgrund("E03", Optional.of("ZW6"))),
        List.of(new Utilmd.Antwortstatus("A51", "E_0623")),
        Optional.empty(),
        List.of(lokation),
        List.of(),
        Optional.of(fakes.vorgaenge.laden(vorgang).orElseThrow().kopf().vorgangsnummer()),
        List.of(),
        List.of());
  }

  private NachrichtGeprueft aperak(
      String dokumentenname, Optional<String> bezugDokument, List<Aperak.Anwendungsfehler> fehler) {
    return eingang(
        new Aperak(
            new Nachrichtenkopf("1", Nachrichtenkennung.APERAK),
            dokumentenname,
            "AP" + UUID.randomUUID().toString().substring(0, 8),
            JETZT,
            "MK1",
            JETZT,
            bezugDokument,
            Optional.empty(),
            NETZ,
            WIR,
            fehler),
        "APERAK",
        List.of());
  }

  private NachrichtGeprueft eingang(
      Nachricht nachricht, String typ, List<VerarbeitbarerGeschaeftsvorfall> verarbeitbar) {
    var bytes = new Testinterchange(new Testkennungen(9), JETZT).bytes(NETZ, WIR, nachricht);
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var id = UUID.randomUUID();
      Prozessumgebung.ROHLINGE.put(id, new Nachrichtensammler(leser).next());
      return new NachrichtGeprueft(
          UUID.randomUUID(),
          id,
          UUID.randomUUID(),
          MANDANT,
          typ,
          LocalDate.of(2026, 10, 1),
          JETZT,
          verarbeitbar);
    }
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

  private void verarbeiten(NachrichtGeprueft geprueft) {
    Mandantenkontext.mit(MANDANT, () -> fakes.nachrichtVerarbeiten().verarbeiten(geprueft));
  }
}
