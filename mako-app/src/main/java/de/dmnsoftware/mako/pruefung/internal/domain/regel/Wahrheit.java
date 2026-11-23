package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;

public enum Wahrheit {
  WAHR,
  FALSCH,
  UNBEKANNT;

  public static Wahrheit von(boolean wert) {
    return wert ? WAHR : FALSCH;
  }

  public Wahrheit und(Wahrheit andere) {
    if (this == FALSCH || andere == FALSCH) {
      return FALSCH;
    }
    return this == WAHR && andere == WAHR ? WAHR : UNBEKANNT;
  }

  public Wahrheit oder(Wahrheit andere) {
    if (this == WAHR || andere == WAHR) {
      return WAHR;
    }
    return this == FALSCH && andere == FALSCH ? FALSCH : UNBEKANNT;
  }

  public Wahrheit nicht() {
    return switch (this) {
      case WAHR -> FALSCH;
      case FALSCH -> WAHR;
      case UNBEKANNT -> UNBEKANNT;
    };
  }

  public static Wahrheit genauEines(List<Wahrheit> werte) {
    long wahr = werte.stream().filter(wert -> wert == WAHR).count();
    if (wahr > 1) {
      return FALSCH;
    }
    if (werte.contains(UNBEKANNT)) {
      return UNBEKANNT;
    }
    return von(wahr == 1);
  }
}
