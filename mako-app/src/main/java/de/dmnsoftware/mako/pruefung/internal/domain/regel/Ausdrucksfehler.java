package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public final class Ausdrucksfehler extends RuntimeException {

  private final int stelle;

  public Ausdrucksfehler(String meldung, int stelle) {
    super(stelle < 0 ? meldung : meldung + " an Stelle " + (stelle + 1));
    this.stelle = stelle;
  }

  public Ausdrucksfehler(String meldung) {
    this(meldung, -1);
  }

  public int stelle() {
    return stelle;
  }
}
