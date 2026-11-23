package de.dmnsoftware.kalender;

import java.time.Year;

public final class KalenderjahrFehlt extends RuntimeException {

  private final Year jahr;

  public KalenderjahrFehlt(Year jahr) {
    super("Für " + jahr + " sind keine Feiertage hinterlegt");
    this.jahr = jahr;
  }

  public Year jahr() {
    return jahr;
  }
}
