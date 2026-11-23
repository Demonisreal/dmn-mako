package de.dmnsoftware.mako.pruefung.api;

import java.util.List;

public sealed interface Ausgangsbefund {

  record Fehlerfrei(String regelstand) implements Ausgangsbefund {}

  record Fehlerhaft(String regelstand, List<Ausgangsverstoss> verstoesse)
      implements Ausgangsbefund {

    public Fehlerhaft {
      verstoesse = List.copyOf(verstoesse);
    }
  }

  record Ausgangsverstoss(String fehlercode, String bedingung, List<String> fehlerort) {

    public Ausgangsverstoss {
      fehlerort = List.copyOf(fehlerort);
    }
  }
}
