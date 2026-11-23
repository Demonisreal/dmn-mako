package de.dmnsoftware.edifact.syntax;

public record LeseGrenzen(
    int segmentlaenge,
    int elementeJeSegment,
    int komponentenJeElement,
    long gesamtbytes,
    int segmenteJeNachricht,
    int nachrichtenJeInterchange) {

  public static final LeseGrenzen STANDARD =
      new LeseGrenzen(8_192, 99, 99, 256L * 1024 * 1024, 999_999, 999_999);

  private static final int N6 = 999_999;

  public LeseGrenzen {
    if (segmentlaenge < 4
        || elementeJeSegment < 1
        || komponentenJeElement < 1
        || gesamtbytes < 1
        || segmenteJeNachricht < 2
        || nachrichtenJeInterchange < 1) {
      throw new IllegalArgumentException("Lesegrenzen zu klein");
    }
    if (segmenteJeNachricht > N6 || nachrichtenJeInterchange > N6) {
      throw new IllegalArgumentException("UNT und UNZ zählen höchstens n..6");
    }
  }
}
