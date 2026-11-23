package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;

final class MsconsLeser {

  private final Trennzeichen trennzeichen;

  MsconsLeser(Trennzeichen trennzeichen) {
    this.trennzeichen = trennzeichen;
  }

  Mscons lesen(Nachrichtenrohling rohling) {
    var zeiger = new Lesezeiger(rohling, trennzeichen);
    var beleg = zeiger.belegkopf(true);
    Pruefidentifikator pruefidentifikator = null;
    for (; !zeiger.amEnde() && !zeiger.steht("UNS"); zeiger.weiter()) {
      if (zeiger.steht("RFF", "Z13")) {
        pruefidentifikator = zeiger.umwandeln(0, 1, Pruefidentifikator::aus);
      } else {
        zeiger.merkePartner();
      }
    }
    if (pruefidentifikator == null) {
      throw zeiger.fehlt("RFF+Z13");
    }
    var absender = zeiger.absender();
    var empfaenger = zeiger.empfaenger();
    zeiger.erwarte("UNS", "D");
    zeiger.weiter();
    var messreihen = new ArrayList<Mscons.Messreihe>();
    while (!zeiger.amEnde()) {
      messreihen.add(messreihe(zeiger));
    }
    return new Mscons(
        rohling.kopf(),
        beleg.name(),
        beleg.nummer(),
        beleg.funktion(),
        beleg.datum(),
        pruefidentifikator,
        absender,
        empfaenger,
        messreihen);
  }

  private Mscons.Messreihe messreihe(Lesezeiger zeiger) {
    zeiger.erwarte("NAD", "DP");
    zeiger.weiter();
    zeiger.erwarte("LOC", "172");
    var meldepunkt = zeiger.umwandeln(1, 0, Meldepunkt::aus);
    zeiger.weiter();
    Optional<Instant> beginn = Optional.empty();
    Optional<Instant> ende = Optional.empty();
    for (; !zeiger.amEnde() && !zeiger.steht("LIN") && !zeiger.steht("NAD"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "DTM+163" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+164" -> ende = Optional.of(zeiger.zeitpunkt());
        default -> {}
      }
    }
    var zeitraum = periode(zeiger, beginn, ende);
    var positionen = new ArrayList<Mscons.Position>();
    while (zeiger.steht("LIN")) {
      positionen.add(position(zeiger));
    }
    return new Mscons.Messreihe(meldepunkt, zeitraum, positionen);
  }

  private Mscons.Position position(Lesezeiger zeiger) {
    var positionsnummer = zeiger.ganzzahl(0, 0, 6);
    zeiger.weiter();
    zeiger.erwarte("PIA", "5");
    var kennzahl = zeiger.text(1, 0);
    var kennzahlart = zeiger.text(1, 1);
    zeiger.weiter();
    var werte = new ArrayList<Mscons.Messwert>();
    while (!zeiger.amEnde() && !zeiger.steht("LIN") && !zeiger.steht("NAD")) {
      if (zeiger.steht("QTY")) {
        werte.add(messwert(zeiger));
      } else {
        zeiger.weiter();
      }
    }
    return new Mscons.Position(positionsnummer, kennzahl, kennzahlart, werte);
  }

  private Mscons.Messwert messwert(Lesezeiger zeiger) {
    var status = zeiger.umwandeln(0, 0, Mscons.Messwertstatus::ausCode);
    var menge = zeiger.zahl(0, 1);
    var einheit = zeiger.optional(0, 2);
    zeiger.weiter();
    Optional<Instant> beginn = Optional.empty();
    Optional<Instant> ende = Optional.empty();
    Optional<Instant> nutzung = Optional.empty();
    for (;
        !zeiger.amEnde() && !zeiger.steht("QTY") && !zeiger.steht("LIN") && !zeiger.steht("NAD");
        zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "DTM+163" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+164" -> ende = Optional.of(zeiger.zeitpunkt());
        case "DTM+7" -> nutzung = Optional.of(zeiger.zeitpunkt());
        default -> {}
      }
    }
    var periode = periode(zeiger, beginn, ende);
    Mscons.Messzeit zeit =
        periode.isPresent()
            ? periode.get()
            : new Mscons.Nutzungszeitpunkt(
                nutzung.orElseThrow(() -> zeiger.fehlt("DTM+163/164 oder DTM+7")));
    return new Mscons.Messwert(status, menge, einheit, zeit);
  }

  private static Optional<Mscons.Messperiode> periode(
      Lesezeiger zeiger, Optional<Instant> beginn, Optional<Instant> ende) {
    if (beginn.isPresent() != ende.isPresent()) {
      throw zeiger.fehlt(beginn.isPresent() ? "DTM+164" : "DTM+163");
    }
    return beginn.map(start -> new Mscons.Messperiode(start, ende.orElseThrow()));
  }
}
