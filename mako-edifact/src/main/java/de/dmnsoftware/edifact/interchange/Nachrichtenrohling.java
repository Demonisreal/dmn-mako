package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;

public record Nachrichtenrohling(
    Segment unb, Nachrichtenkopf kopf, GelesenesSegment unh, List<GelesenesSegment> segmente) {

  public Nachrichtenrohling {
    segmente = List.copyOf(segmente);
  }
}
