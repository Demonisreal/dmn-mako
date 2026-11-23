package de.dmnsoftware.edifact.interchange;

import java.util.Optional;

public record Uebermittlungsstatus(int folgenummer, Optional<String> ersteOderLetzte) {

  public Uebermittlungsstatus {
    if (folgenummer < 0 || folgenummer > 99) {
      throw new IllegalArgumentException("Übermittlungsfolgenummer ist nicht n..2");
    }
    if (ersteOderLetzte
        .filter(kennzeichen -> !kennzeichen.equals("C") && !kennzeichen.equals("F"))
        .isPresent()) {
      throw new IllegalArgumentException("Erste und letzte Übermittlung ist C oder F");
    }
  }
}
