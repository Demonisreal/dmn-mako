package de.dmnsoftware.simulator.netzbetreiber;

import java.time.Instant;

public sealed interface Beendigungsantwort {

  String anfrage();

  String code();

  Instant uebertragungszeitpunkt();

  record Zustimmung(String anfrage, String code, Instant uebertragungszeitpunkt)
      implements Beendigungsantwort {}

  record Widerspruch(String anfrage, String code, Instant uebertragungszeitpunkt)
      implements Beendigungsantwort {}
}
