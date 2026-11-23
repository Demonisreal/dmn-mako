package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.Datenelement;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public record Contrl(
    Nachrichtenkopf kopf, Uebertragungsdateiantwort antwort, List<Nachrichtenantwort> nachrichten)
    implements Nachricht {

  public Contrl {
    if (!kopf.kennung().typ().equals("CONTRL")) {
      throw new IllegalArgumentException("Kopf gehört nicht zu einer CONTRL");
    }
    nachrichten = List.copyOf(nachrichten);
  }

  public enum Aktion {
    ZURUECKGEWIESEN("4"),
    BESTAETIGT("7");

    private final String code;

    Aktion(String code) {
      this.code = code;
    }

    public String code() {
      return code;
    }

    public static Aktion ausCode(String code) {
      return Arrays.stream(values())
          .filter(aktion -> aktion.code.equals(code))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unbekannte Aktion"));
    }
  }

  public record Partnerangabe(String id, String qualifier) {

    public Partnerangabe {
      if (id.isEmpty()) {
        throw new IllegalArgumentException("Partnerangabe ohne Bezeichnung");
      }
    }

    public static Partnerangabe aus(MarktpartnerId partner) {
      return new Partnerangabe(partner.id(), partner.vergabestelle().unbCode());
    }
  }

  public record Uebertragungsdateiantwort(
      String datenaustauschreferenz,
      Partnerangabe absender,
      Partnerangabe empfaenger,
      Aktion aktion,
      OptionalInt fehlercode,
      Optional<String> servicesegment,
      Optional<Fehlerstelle> fehlerstelle) {

    public Uebertragungsdateiantwort {
      if (datenaustauschreferenz.isEmpty() || servicesegment.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im UCI");
      }
      pruefeFehlercode(fehlercode);
    }
  }

  public record Nachrichtenantwort(
      String nachrichtenreferenz,
      Datenelement kennung,
      Aktion aktion,
      OptionalInt fehlercode,
      Optional<String> servicesegment,
      Optional<Fehlerstelle> fehlerstelle,
      List<Segmentfehler> segmentfehler) {

    public Nachrichtenantwort {
      if (nachrichtenreferenz.isEmpty() || servicesegment.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im UCM");
      }
      if (aktion != Aktion.ZURUECKGEWIESEN) {
        throw new IllegalArgumentException("UCM kennt als Aktion nur 4");
      }
      kennung = kennung.gekuerzt();
      pruefeFehlercode(fehlercode);
      segmentfehler = List.copyOf(segmentfehler);
    }
  }

  public record Segmentfehler(
      int segmentposition, OptionalInt fehlercode, List<Datenelementfehler> elementfehler) {

    public Segmentfehler {
      if (segmentposition < 1 || segmentposition > 999_999) {
        throw new IllegalArgumentException("Segmentposition ist nicht n..6");
      }
      pruefeFehlercode(fehlercode);
      elementfehler = List.copyOf(elementfehler);
    }
  }

  public record Datenelementfehler(int fehlercode, Fehlerstelle stelle) {

    public Datenelementfehler {
      pruefeFehlercode(OptionalInt.of(fehlercode));
    }
  }

  public record Fehlerstelle(int elementposition, OptionalInt komponentenposition) {

    public Fehlerstelle {
      if (elementposition < 1
          || elementposition > 999
          || komponentenposition.isPresent()
              && (komponentenposition.getAsInt() < 1 || komponentenposition.getAsInt() > 999)) {
        throw new IllegalArgumentException("Fehlerstelle ist nicht n..3");
      }
    }
  }

  private static void pruefeFehlercode(OptionalInt fehlercode) {
    if (fehlercode.isPresent() && (fehlercode.getAsInt() < 0 || fehlercode.getAsInt() > 99)) {
      throw new IllegalArgumentException("Syntaxfehlercode ist nicht n..2");
    }
  }
}
