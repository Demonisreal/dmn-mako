package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class UtilmdLeser {

  private final Trennzeichen trennzeichen;

  UtilmdLeser(Trennzeichen trennzeichen) {
    this.trennzeichen = trennzeichen;
  }

  Utilmd lesen(Nachrichtenrohling rohling) {
    var zeiger = new Lesezeiger(rohling, trennzeichen);
    var beleg = zeiger.belegkopf(false);
    for (; !zeiger.amEnde() && !zeiger.steht("IDE"); zeiger.weiter()) {
      zeiger.merkePartner();
    }
    var absender = zeiger.absender();
    var empfaenger = zeiger.empfaenger();
    var vorgaenge = new ArrayList<Utilmd.Vorgang>();
    while (!zeiger.amEnde()) {
      if (zeiger.steht("IDE", "24")) {
        vorgaenge.add(vorgang(zeiger));
      } else {
        zeiger.weiter();
        zeiger.ueberspringeBis("IDE");
      }
    }
    return new Utilmd(
        rohling.kopf(),
        beleg.name(),
        beleg.nummer(),
        beleg.datum(),
        absender,
        empfaenger,
        vorgaenge);
  }

  private Utilmd.Vorgang vorgang(Lesezeiger zeiger) {
    var vorgangsnummer = zeiger.text(1, 0);
    zeiger.weiter();
    Pruefidentifikator pruefidentifikator = null;
    Optional<Instant> beginn = Optional.empty();
    Optional<Instant> ende = Optional.empty();
    Optional<LocalDate> uebertragungstag = Optional.empty();
    Optional<Instant> lieferbeginnInBearbeitung = Optional.empty();
    Optional<Instant> naechsteBearbeitung = Optional.empty();
    Optional<Utilmd.Transaktionsgrund> transaktionsgrund = Optional.empty();
    Optional<Utilmd.Antwortstatus> antwortDesDritten = Optional.empty();
    Optional<String> bezugsvorgang = Optional.empty();
    var antworten = new ArrayList<Utilmd.Antwortstatus>();
    var marktlokationen = new ArrayList<MaloId>();
    var messlokationen = new ArrayList<MeloId>();
    var sequenzen = new ArrayList<Utilmd.Sequenz>();
    var beteiligte = new ArrayList<Utilmd.Beteiligter>();
    while (!zeiger.amEnde() && !zeiger.steht("IDE")) {
      if (zeiger.steht("SEQ")) {
        sequenzen.add(sequenz(zeiger));
        continue;
      }
      switch (zeiger.kennzeichen()) {
        case "DTM+92" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+93" -> ende = Optional.of(zeiger.zeitpunkt());
        case "DTM+154" -> uebertragungstag = Optional.of(zeiger.datum());
        case "DTM+Z07" -> lieferbeginnInBearbeitung = Optional.of(zeiger.zeitpunkt());
        case "DTM+Z08" -> naechsteBearbeitung = Optional.of(zeiger.zeitpunkt());
        case "STS+7" ->
            transaktionsgrund =
                Optional.of(new Utilmd.Transaktionsgrund(zeiger.text(2, 0), zeiger.optional(3, 0)));
        case "STS+E01" -> antworten.add(antwortstatus(zeiger));
        case "STS+Z35" -> antwortDesDritten = Optional.of(antwortstatus(zeiger));
        case "LOC+Z16" -> marktlokationen.add(zeiger.umwandeln(1, 0, MaloId::new));
        case "LOC+Z17" -> messlokationen.add(zeiger.umwandeln(1, 0, MeloId::new));
        case "RFF+Z13" -> pruefidentifikator = zeiger.umwandeln(0, 1, Pruefidentifikator::aus);
        case "RFF+TN" -> bezugsvorgang = Optional.of(zeiger.text(0, 1));
        default -> {
          if (zeiger.steht("NAD")) {
            beteiligter(zeiger).ifPresent(beteiligte::add);
          }
        }
      }
      zeiger.weiter();
    }
    if (pruefidentifikator == null) {
      throw zeiger.fehlt("RFF+Z13 im Vorgang");
    }
    return new Utilmd.Vorgang(
        vorgangsnummer,
        pruefidentifikator,
        beginn,
        ende,
        uebertragungstag,
        lieferbeginnInBearbeitung,
        naechsteBearbeitung,
        transaktionsgrund,
        antworten,
        antwortDesDritten,
        marktlokationen,
        messlokationen,
        bezugsvorgang,
        sequenzen,
        beteiligte);
  }

  private static Utilmd.Antwortstatus antwortstatus(Lesezeiger zeiger) {
    return new Utilmd.Antwortstatus(zeiger.text(2, 0), zeiger.text(2, 1));
  }

  private static Utilmd.Sequenz sequenz(Lesezeiger zeiger) {
    var handlung = zeiger.text(0, 0);
    var folgenummer = zeiger.optional(1, 0);
    zeiger.weiter();
    Optional<Utilmd.Produkt> produkt = Optional.empty();
    var merkmale = new ArrayList<Utilmd.Merkmal>();
    for (;
        !zeiger.amEnde() && !zeiger.steht("SEQ") && !zeiger.steht("NAD") && !zeiger.steht("IDE");
        zeiger.weiter()) {
      if (zeiger.steht("PIA", "5")) {
        produkt = Optional.of(new Utilmd.Produkt(zeiger.text(1, 0), zeiger.text(1, 1)));
      } else if (zeiger.steht("CCI")) {
        merkmale.add(merkmal(zeiger));
      } else if (zeiger.steht("CAV") && !merkmale.isEmpty()) {
        var letztes = merkmale.removeLast();
        var werte = new ArrayList<>(letztes.werte());
        werte.add(
            new Utilmd.Merkmalswert(
                zeiger.text(0, 0), zeiger.optional(0, 1), zeiger.optional(0, 3)));
        merkmale.add(
            new Utilmd.Merkmal(letztes.klasse(), letztes.merkmal(), letztes.auspraegung(), werte));
      }
    }
    return new Utilmd.Sequenz(handlung, folgenummer, produkt, merkmale);
  }

  private static Utilmd.Merkmal merkmal(Lesezeiger zeiger) {
    var klasse = zeiger.optional(0, 0);
    var merkmal = zeiger.optional(2, 0);
    if (klasse.isEmpty() && merkmal.isEmpty()) {
      throw zeiger.fehler(Grund.PFLICHTANGABE_FEHLT, "CCI ohne Klasse und Merkmal", 0, 0);
    }
    return new Utilmd.Merkmal(klasse, merkmal, zeiger.optional(3, 0), List.of());
  }

  private static Optional<Utilmd.Beteiligter> beteiligter(Lesezeiger zeiger) {
    var rolle = zeiger.text(0, 0);
    if (!zeiger.element(1).istLeer()) {
      return Optional.of(
          new Utilmd.Beteiligter.Marktpartner(
              rolle, zeiger.marktpartner(1, 2, Vergabestelle::ausNadCode)));
    }
    if (zeiger.element(3).istLeer()) {
      return Optional.empty();
    }
    var name = zeiger.element(3).komponenten();
    if (name.size() > 6) {
      throw zeiger.fehler(Grund.WERT_UNGUELTIG, "höchstens fünf Namensteile", 3, 6);
    }
    if (name.getFirst().isEmpty()) {
      throw zeiger.fehler(Grund.PFLICHTANGABE_FEHLT, "Name fehlt", 3, 0);
    }
    var struktur = zeiger.text(3, 5);
    var anschrift =
        zeiger.element(4).istLeer()
            ? Optional.<Utilmd.Anschrift>empty()
            : Optional.of(anschrift(zeiger));
    return Optional.of(
        new Utilmd.Beteiligter.Kunde(
            rolle, new Utilmd.Name(name.subList(0, 5), struktur), anschrift));
  }

  private static Utilmd.Anschrift anschrift(Lesezeiger zeiger) {
    var strasse = zeiger.element(4).komponenten();
    if (strasse.size() > 4) {
      throw zeiger.fehler(Grund.WERT_UNGUELTIG, "höchstens vier Straßenteile", 4, 4);
    }
    if (strasse.getFirst().isEmpty()) {
      throw zeiger.fehler(Grund.PFLICHTANGABE_FEHLT, "Straße fehlt", 4, 0);
    }
    return new Utilmd.Anschrift(
        strasse, zeiger.text(5, 0), zeiger.optional(7, 0), zeiger.text(8, 0));
  }
}
