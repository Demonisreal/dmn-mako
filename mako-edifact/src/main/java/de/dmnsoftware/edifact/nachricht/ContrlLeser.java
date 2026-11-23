package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.util.ArrayList;
import java.util.Optional;
import java.util.OptionalInt;

final class ContrlLeser {

  private final Trennzeichen trennzeichen;

  ContrlLeser(Trennzeichen trennzeichen) {
    this.trennzeichen = trennzeichen;
  }

  Contrl lesen(Nachrichtenrohling rohling) {
    var zeiger = new Lesezeiger(rohling, trennzeichen);
    zeiger.erwarte("UCI");
    var antwort =
        new Contrl.Uebertragungsdateiantwort(
            zeiger.text(0, 0),
            partner(zeiger, 1),
            partner(zeiger, 2),
            zeiger.umwandeln(3, 0, Contrl.Aktion::ausCode),
            fehlercode(zeiger, 4),
            zeiger.optional(5, 0),
            fehlerstelle(zeiger, 6));
    zeiger.weiter();
    var nachrichten = new ArrayList<Contrl.Nachrichtenantwort>();
    while (!zeiger.amEnde()) {
      zeiger.erwarte("UCM");
      nachrichten.add(nachrichtenantwort(zeiger));
    }
    return new Contrl(rohling.kopf(), antwort, nachrichten);
  }

  private Contrl.Nachrichtenantwort nachrichtenantwort(Lesezeiger zeiger) {
    var referenz = zeiger.text(0, 0);
    var kennung = zeiger.element(1);
    var aktion = zeiger.umwandeln(2, 0, Contrl.Aktion::ausCode);
    if (aktion != Contrl.Aktion.ZURUECKGEWIESEN) {
      throw zeiger.fehler(Grund.WERT_UNGUELTIG, "UCM kennt als Aktion nur 4", 2, 0);
    }
    var fehlercode = fehlercode(zeiger, 3);
    var servicesegment = zeiger.optional(4, 0);
    var fehlerstelle = fehlerstelle(zeiger, 5);
    zeiger.weiter();
    var segmentfehler = new ArrayList<Contrl.Segmentfehler>();
    while (zeiger.steht("UCS")) {
      var segmentposition = zeiger.position(0, 0, 6);
      var segmentcode = fehlercode(zeiger, 1);
      zeiger.weiter();
      var elementfehler = new ArrayList<Contrl.Datenelementfehler>();
      while (zeiger.steht("UCD")) {
        var stelle =
            fehlerstelle(zeiger, 1)
                .orElseThrow(() -> zeiger.fehler(Grund.PFLICHTANGABE_FEHLT, "S011", 1, 0));
        elementfehler.add(new Contrl.Datenelementfehler(zeiger.ganzzahl(0, 0, 2), stelle));
        zeiger.weiter();
      }
      segmentfehler.add(new Contrl.Segmentfehler(segmentposition, segmentcode, elementfehler));
    }
    return new Contrl.Nachrichtenantwort(
        referenz, kennung, aktion, fehlercode, servicesegment, fehlerstelle, segmentfehler);
  }

  private static Contrl.Partnerangabe partner(Lesezeiger zeiger, int element) {
    return new Contrl.Partnerangabe(
        zeiger.text(element, 0), zeiger.optional(element, 1).orElse(""));
  }

  private static OptionalInt fehlercode(Lesezeiger zeiger, int element) {
    return zeiger.optional(element, 0).isPresent()
        ? OptionalInt.of(zeiger.ganzzahl(element, 0, 2))
        : OptionalInt.empty();
  }

  private static Optional<Contrl.Fehlerstelle> fehlerstelle(Lesezeiger zeiger, int element) {
    if (zeiger.optional(element, 0).isEmpty() && zeiger.optional(element, 1).isEmpty()) {
      return Optional.empty();
    }
    var elementposition = zeiger.position(element, 0, 3);
    var komponentenposition =
        zeiger.optional(element, 1).isPresent()
            ? OptionalInt.of(zeiger.position(element, 1, 3))
            : OptionalInt.empty();
    return Optional.of(new Contrl.Fehlerstelle(elementposition, komponentenposition));
  }
}
