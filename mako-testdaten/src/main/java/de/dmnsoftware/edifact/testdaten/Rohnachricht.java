package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;

public record Rohnachricht(Nachrichtenkopf kopf, List<Segment> segmente) {

  public Rohnachricht {
    segmente = List.copyOf(segmente);
  }
}
