package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.syntax.Datenelement;
import java.util.stream.Stream;

public record Nachrichtenkennung(
    String typ, String version, String freigabe, String organisation, String anwendungscode) {

  public static final Nachrichtenkennung UTILMD =
      new Nachrichtenkennung("UTILMD", "D", "11A", "UN", "S2.2");
  public static final Nachrichtenkennung MSCONS =
      new Nachrichtenkennung("MSCONS", "D", "04B", "UN", "2.5");
  public static final Nachrichtenkennung APERAK =
      new Nachrichtenkennung("APERAK", "D", "07B", "UN", "2.2");
  public static final Nachrichtenkennung CONTRL =
      new Nachrichtenkennung("CONTRL", "D", "3", "UN", "2.0b");

  public Nachrichtenkennung {
    if (Stream.of(typ, version, freigabe, organisation, anwendungscode).anyMatch(String::isEmpty)) {
      throw new IllegalArgumentException("Nachrichtenkennung ist unvollständig");
    }
  }

  public Datenelement alsDatenelement() {
    return Datenelement.of(typ, version, freigabe, organisation, anwendungscode);
  }
}
