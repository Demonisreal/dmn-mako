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
    Optional<String> stornoreferenz = Optional.empty();
    Optional<String> anforderungsreferenz = Optional.empty();
    for (; !zeiger.amEnde() && !zeiger.steht("UNS"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "RFF+Z13" -> pruefidentifikator = zeiger.umwandeln(0, 1, Pruefidentifikator::aus);
        case "RFF+ACW" -> stornoreferenz = Optional.of(zeiger.text(0, 1));
        case "RFF+AGI" -> anforderungsreferenz = Optional.of(zeiger.text(0, 1));
        default -> zeiger.merkePartner();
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
        stornoreferenz,
        anforderungsreferenz,
        absender,
        empfaenger,
        messreihen);
  }

  private Mscons.Messreihe messreihe(Lesezeiger zeiger) {
    zeiger.erwarte("NAD", "DP");
    zeiger.weiter();
    zeiger.erwarte("LOC", "172");
    Optional<Meldepunkt> meldepunkt =
        zeiger.optional(1, 0).isPresent()
            ? Optional.of(zeiger.umwandeln(1, 0, Meldepunkt::aus))
            : Optional.empty();
    zeiger.weiter();
    Optional<Instant> beginn = Optional.empty();
    Optional<Instant> ende = Optional.empty();
    Optional<String> geraetenummer = Optional.empty();
    Optional<String> konfigurationsId = Optional.empty();
    for (; !zeiger.amEnde() && !zeiger.steht("LIN") && !zeiger.steht("NAD"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "DTM+163" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+164" -> ende = Optional.of(zeiger.zeitpunkt());
        case "RFF+MG" -> geraetenummer = Optional.of(zeiger.text(0, 1));
        case "RFF+AGK" -> konfigurationsId = Optional.of(zeiger.text(0, 1));
        default -> {}
      }
    }
    var zeitraum = periode(zeiger, beginn, ende);
    var positionen = new ArrayList<Mscons.Position>();
    while (zeiger.steht("LIN")) {
      positionen.add(position(zeiger));
    }
    return new Mscons.Messreihe(meldepunkt, zeitraum, geraetenummer, konfigurationsId, positionen);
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
    Optional<Mscons.Ablesung> ablesung = Optional.empty();
    Optional<Instant> aenderung = Optional.empty();
    var statusangaben = new ArrayList<Mscons.Statusangabe>();
    for (;
        !zeiger.amEnde() && !zeiger.steht("QTY") && !zeiger.steht("LIN") && !zeiger.steht("NAD");
        zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "DTM+163" -> beginn = Optional.of(zeiger.zeitpunkt());
        case "DTM+164" -> ende = Optional.of(zeiger.zeitpunkt());
        case "DTM+7" -> nutzung = Optional.of(zeiger.zeitpunkt());
        case "DTM+9" -> ablesung = Optional.of(ablesung(zeiger));
        case "DTM+60" -> aenderung = Optional.of(zeiger.zeitpunkt());
        default -> {
          if (zeiger.steht("STS")) {
            statusangaben.add(
                new Mscons.Statusangabe(
                    zeiger.text(0, 0), zeiger.optional(1, 0), zeiger.optional(2, 0)));
          }
        }
      }
    }
    var periode = periode(zeiger, beginn, ende);
    Mscons.Messzeit zeit =
        periode.isPresent()
            ? periode.get()
            : new Mscons.Nutzungszeitpunkt(
                nutzung.orElseThrow(() -> zeiger.fehlt("DTM+163/164 oder DTM+7")));
    return new Mscons.Messwert(status, menge, einheit, zeit, ablesung, aenderung, statusangaben);
  }

  private static Mscons.Ablesung ablesung(Lesezeiger zeiger) {
    return zeiger.optional(0, 2).filter("102"::equals).isPresent()
        ? new Mscons.Ablesedatum(zeiger.datum())
        : new Mscons.Ablesezeitpunkt(zeiger.zeitpunkt());
  }

  private static Optional<Mscons.Messperiode> periode(
      Lesezeiger zeiger, Optional<Instant> beginn, Optional<Instant> ende) {
    if (beginn.isPresent() != ende.isPresent()) {
      throw zeiger.fehlt(beginn.isPresent() ? "DTM+164" : "DTM+163");
    }
    return beginn.map(start -> new Mscons.Messperiode(start, ende.orElseThrow()));
  }
}
