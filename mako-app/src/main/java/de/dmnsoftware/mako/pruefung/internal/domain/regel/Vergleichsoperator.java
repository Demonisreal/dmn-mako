package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public enum Vergleichsoperator {
  KLEINER,
  KLEINER_GLEICH,
  GLEICH,
  UNGLEICH,
  GROESSER_GLEICH,
  GROESSER;

  public boolean gilt(int vergleich) {
    return switch (this) {
      case KLEINER -> vergleich < 0;
      case KLEINER_GLEICH -> vergleich <= 0;
      case GLEICH -> vergleich == 0;
      case UNGLEICH -> vergleich != 0;
      case GROESSER_GLEICH -> vergleich >= 0;
      case GROESSER -> vergleich > 0;
    };
  }
}
