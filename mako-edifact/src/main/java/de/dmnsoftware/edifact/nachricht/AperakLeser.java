package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class AperakLeser {

  private final Trennzeichen trennzeichen;

  AperakLeser(Trennzeichen trennzeichen) {
    this.trennzeichen = trennzeichen;
  }

  Aperak lesen(Nachrichtenrohling rohling) {
    var zeiger = new Lesezeiger(rohling, trennzeichen);
    var beleg = zeiger.belegkopf(false);
    String bezugDatenaustausch = null;
    Instant bezugsdatum = null;
    Optional<String> bezugDokument = Optional.empty();
    Optional<String> bezugVorgang = Optional.empty();
    for (; !zeiger.amEnde() && !zeiger.steht("ERC"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "RFF+ACE" -> bezugDatenaustausch = zeiger.text(0, 1);
        case "DTM+171" -> bezugsdatum = zeiger.zeitpunkt();
        case "RFF+AGO" -> bezugDokument = Optional.of(zeiger.text(0, 1));
        case "RFF+TN" -> bezugVorgang = Optional.of(zeiger.text(0, 1));
        default -> zeiger.merkePartner();
      }
    }
    if (bezugDatenaustausch == null) {
      throw zeiger.fehlt("RFF+ACE");
    }
    if (bezugsdatum == null) {
      throw zeiger.fehlt("DTM+171");
    }
    var absender = zeiger.absender();
    var empfaenger = zeiger.empfaenger();
    var anwendungsfehler = new ArrayList<Aperak.Anwendungsfehler>();
    while (zeiger.steht("ERC")) {
      anwendungsfehler.add(anwendungsfehler(zeiger));
    }
    return new Aperak(
        rohling.kopf(),
        beleg.name(),
        beleg.nummer(),
        beleg.datum(),
        bezugDatenaustausch,
        bezugsdatum,
        bezugDokument,
        bezugVorgang,
        absender,
        empfaenger,
        anwendungsfehler);
  }

  private Aperak.Anwendungsfehler anwendungsfehler(Lesezeiger zeiger) {
    var fehlercode = zeiger.text(0, 0);
    zeiger.weiter();
    String nachrichtenreferenz = null;
    String dokumentennummer = null;
    Optional<String> vorgangsnummer = Optional.empty();
    List<String> fehlerort = List.of();
    for (; !zeiger.amEnde() && !zeiger.steht("ERC"); zeiger.weiter()) {
      switch (zeiger.kennzeichen()) {
        case "RFF+ACW" -> nachrichtenreferenz = zeiger.text(0, 1);
        case "RFF+AGO" -> dokumentennummer = zeiger.text(0, 1);
        case "RFF+TN" -> vorgangsnummer = Optional.of(zeiger.text(0, 1));
        case "FTX+Z02" -> fehlerort = fehlerort(zeiger);
        default -> {}
      }
    }
    if (nachrichtenreferenz == null) {
      throw zeiger.fehlt("RFF+ACW zum ERC");
    }
    if (dokumentennummer == null) {
      throw zeiger.fehlt("RFF+AGO zum ERC");
    }
    return new Aperak.Anwendungsfehler(
        fehlercode, nachrichtenreferenz, dokumentennummer, vorgangsnummer, fehlerort);
  }

  private static List<String> fehlerort(Lesezeiger zeiger) {
    var teile = zeiger.element(3).komponenten();
    if (teile.size() > 5) {
      throw zeiger.fehler(Grund.WERT_UNGUELTIG, "höchstens fünf Textteile", 3, 5);
    }
    var fehlerort = new ArrayList<String>();
    for (int i = 0; i < teile.size(); i++) {
      fehlerort.add(zeiger.text(3, i));
    }
    return fehlerort;
  }
}
