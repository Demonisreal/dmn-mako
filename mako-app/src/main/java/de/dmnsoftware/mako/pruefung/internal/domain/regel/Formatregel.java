package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.math.BigDecimal;

public sealed interface Formatregel {

  record Zahl() implements Formatregel {}

  record Ganzzahl(long mindestens) implements Formatregel {}

  record Zahlbereich(Vergleichsoperator operator, BigDecimal grenze) implements Formatregel {}

  record Nachkommastellen(int hoechstens) implements Formatregel {}

  record Endung(String endung) implements Formatregel {}

  record Ausschnitt(int von, int bis, String gleich) implements Formatregel {

    public Ausschnitt {
      if (von < 1 || bis < von) {
        throw new IllegalArgumentException("Ausschnitt mit unsinnigen Stellen");
      }
    }
  }

  record Grossbuchstaben() implements Formatregel {}
}
