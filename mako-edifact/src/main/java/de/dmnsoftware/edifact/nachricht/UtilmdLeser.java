package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.util.ArrayList;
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
    Optional<String> transaktionsgrund = Optional.empty();
    Optional<String> bezugsvorgang = Optional.empty();
    var antworten = new ArrayList<Utilmd.Antwortstatus>();
    var marktlokationen = new ArrayList<MaloId>();
    var messlokationen = new ArrayList<MeloId>();
    for (; !zeiger.amEnde() && !zeiger.steht("IDE"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "DTM+92" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+93" -> ende = Optional.of(zeiger.zeitpunkt());
        case "STS+7" -> transaktionsgrund = Optional.of(zeiger.text(2, 0));
        case "STS+E01" ->
            antworten.add(new Utilmd.Antwortstatus(zeiger.text(2, 0), zeiger.text(2, 1)));
        case "LOC+Z16" -> marktlokationen.add(zeiger.umwandeln(1, 0, MaloId::new));
        case "LOC+Z17" -> messlokationen.add(zeiger.umwandeln(1, 0, MeloId::new));
        case "RFF+Z13" -> pruefidentifikator = zeiger.umwandeln(0, 1, Pruefidentifikator::aus);
        case "RFF+TN" -> bezugsvorgang = Optional.of(zeiger.text(0, 1));
        default -> {}
      }
    }
    if (pruefidentifikator == null) {
      throw zeiger.fehlt("RFF+Z13 im Vorgang");
    }
    return new Utilmd.Vorgang(
        vorgangsnummer,
        pruefidentifikator,
        beginn,
        ende,
        transaktionsgrund,
        antworten,
        marktlokationen,
        messlokationen,
        bezugsvorgang);
  }
}
