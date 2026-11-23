package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentmuster;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public sealed interface Praedikat {

  record Vorhanden(Segmentpfad pfad, Bereich bereich, Optional<Elementwert> element)
      implements Praedikat {

    public Vorhanden(Segmentpfad pfad, Bereich bereich) {
      this(pfad, bereich, Optional.empty());
    }
  }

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

  record Belegt(Wertquelle quelle) implements Praedikat {}

  record Laenge(Wertquelle quelle, int zeichen) implements Praedikat {}

  record Vergleich(
      Wertquelle links, Vergleichsoperator operator, Wertquelle rechts, Vergleichsart art)
      implements Praedikat {}

  record AlleGleich(Wertpfad pfad, Bereich bereich) implements Praedikat {}

  record Zeitabstand(
      Wertpfad punkt,
      List<Wertpfad> gegen,
      Bereich bereich,
      Vergleichsoperator operator,
      int stunden,
      int sommerNachWinter,
      int winterNachSommer,
      Zeittabelle tabelle)
      implements Praedikat {

    public Zeitabstand {
      gegen = List.copyOf(gegen);
    }
  }

  record Tagesabstand(Wertpfad punkt, Wertpfad gegen, Bereich bereich, Set<Integer> erlaubt)
      implements Praedikat {

    public Tagesabstand {
      erlaubt = Set.copyOf(erlaubt);
    }
  }

  record Referenz(Wertquelle wert, Wertpfad menge, Bereich bereich) implements Praedikat {}

  record Format(Formatregel regel) implements Praedikat {}

  record Kennungsformat(Kennungsart art) implements Praedikat {}

  record Zeitzone(boolean sommerzeit, Zeittabelle tabelle) implements Praedikat {}

  record Monatserster(Zeittabelle tabelle) implements Praedikat {}

  record AnzahlJe(
      Optional<String> gruppe, Optional<Segmentmuster> ausloeser, int anzahl, boolean hoechstens)
      implements Praedikat {}

  record JeWertGenauEinmal(Wertpfad quelle) implements Praedikat {}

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

  record Elementwert(String de, String wert) {}

  sealed interface Wertquelle {

    record EigenerWert() implements Wertquelle {}

    record ImSegment(String de, int vorkommen) implements Wertquelle {}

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
    MESSLOKATION,
    NETZLOKATION,
    TECHNISCHE_RESSOURCE,
    STEUERBARE_RESSOURCE
  }
}
