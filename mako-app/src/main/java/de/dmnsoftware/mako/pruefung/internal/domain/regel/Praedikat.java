package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;
import java.util.Set;

public sealed interface Praedikat {

  record Vorhanden(Segmentpfad pfad, Bereich bereich) implements Praedikat {}

  record Anzahl(Segmentpfad pfad, Bereich bereich, Vergleichsoperator operator, int anzahl)
      implements Praedikat {}

  record Wert(Wertquelle quelle, Set<String> erlaubt, int stelle) implements Praedikat {

    public Wert {
      erlaubt = Set.copyOf(erlaubt);
      if (stelle < 0) {
        throw new IllegalArgumentException("Stelle ist negativ");
      }
    }
  }

  record Laenge(Wertquelle quelle, int zeichen) implements Praedikat {}

  record Vergleich(
      Wertquelle links, Vergleichsoperator operator, Wertquelle rechts, Vergleichsart art)
      implements Praedikat {}

  record Referenz(Wertquelle wert, Wertpfad menge, Bereich bereich) implements Praedikat {}

  record Format(Formatregel regel) implements Praedikat {}

  record Kennungsformat(Kennungsart art) implements Praedikat {}

  record Zeitzone(boolean sommerzeit, Zeittabelle tabelle) implements Praedikat {}

  record GenauEinmalJe(Segmentpfad je) implements Praedikat {}

  record JeWertGenauEinmal(Wertpfad quelle, Wertpfad ziel) implements Praedikat {}

  record Empfangszeitpunkt() implements Praedikat {}

  record Extern(String grund) implements Praedikat {}

  record NichtPruefbar(String grund) implements Praedikat {}

  record Alle(List<Praedikat> teile) implements Praedikat {

    public Alle {
      teile = List.copyOf(teile);
    }
  }

  record Eines(List<Praedikat> teile) implements Praedikat {

    public Eines {
      teile = List.copyOf(teile);
    }
  }

  record Keins(List<Praedikat> teile) implements Praedikat {

    public Keins {
      teile = List.copyOf(teile);
    }
  }

  sealed interface Wertquelle {

    record EigenerWert() implements Wertquelle {}

    record Pfad(Wertpfad pfad, Bereich bereich) implements Wertquelle {}
  }

  enum Vergleichsart {
    TEXT,
    ZAHL,
    ZEITPUNKT,
    DATUM
  }

  enum Kennungsart {
    MARKTLOKATION,
    MESSLOKATION
  }
}
