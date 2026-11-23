package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import java.util.List;
import java.util.Optional;

public final class Huellenpruefer {

  private Huellenpruefer() {}

  public static Optional<String> pruefe(List<Nachrichtenrohling> nachrichten) {
    var typen =
        nachrichten.stream().map(rohling -> rohling.kopf().kennung().typ()).distinct().toList();
    if (typen.size() > 1) {
      return Optional.of("Nachrichtentypen gemischt: " + typen);
    }
    var typ = typen.getFirst();
    if (typ.equals("UTILMD") && nachrichten.size() > 1) {
      return Optional.of("UTILMD mit " + nachrichten.size() + " Nachrichten in einer Datei");
    }
    if (typ.equals("MSCONS")
        && nachrichten.stream().map(Huellenpruefer::pruefidentifikator).distinct().count() > 1) {
      return Optional.of("MSCONS mit verschiedenen Prüfidentifikatoren in einer Datei");
    }
    if (typ.equals("APERAK")
        && nachrichten.stream().filter(rohling -> dokumentenname(rohling).equals("313")).count()
            > 1) {
      return Optional.of("mehrere APERAK mit BGM 313 in einer Datei");
    }
    return Optional.empty();
  }

  private static String pruefidentifikator(Nachrichtenrohling rohling) {
    return rohling.segmente().stream()
        .map(GelesenesSegment::segment)
        .filter(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"))
        .map(segment -> segment.komponente(0, 1))
        .findFirst()
        .orElse("");
  }

  private static String dokumentenname(Nachrichtenrohling rohling) {
    return rohling.segmente().stream()
        .map(GelesenesSegment::segment)
        .filter(segment -> segment.tag().equals("BGM"))
        .map(segment -> segment.komponente(0, 0))
        .findFirst()
        .orElse("");
  }
}
