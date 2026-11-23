package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.Optional;
import java.util.function.Predicate;

public record Huelleneintrag(
    String typ, Optional<String> pruefidentifikator, Optional<String> dokumentenname) {

  public static Huelleneintrag von(Nachrichtenrohling rohling) {
    return new Huelleneintrag(
        rohling.kopf().kennung().typ(),
        erstes(
            rohling,
            segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"),
            1),
        erstes(rohling, segment -> segment.tag().equals("BGM"), 0));
  }

  private static Optional<String> erstes(
      Nachrichtenrohling rohling, Predicate<Segment> passt, int komponente) {
    return rohling.segmente().stream()
        .map(GelesenesSegment::segment)
        .filter(passt)
        .findFirst()
        .map(segment -> segment.komponente(0, komponente))
        .filter(wert -> !wert.isEmpty());
  }
}
