package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import java.util.List;
import java.util.Optional;

public final class Huellenpruefer {

  private Huellenpruefer() {}

  public static Optional<String> pruefe(List<Huelleneintrag> nachrichten) {
    var typen = nachrichten.stream().map(Huelleneintrag::typ).distinct().toList();
    if (typen.size() > 1) {
      return Optional.of("Nachrichtentypen gemischt: " + typen);
    }
    var typ = typen.getFirst();
    if (typ.equals("UTILMD") && nachrichten.size() > 1) {
      return Optional.of("UTILMD mit " + nachrichten.size() + " Nachrichten in einer Datei");
    }
    if (typ.equals("MSCONS")
        && nachrichten.stream()
                .flatMap(eintrag -> eintrag.pruefidentifikator().stream())
                .distinct()
                .count()
            > 1) {
      return Optional.of("MSCONS mit verschiedenen Prüfidentifikatoren in einer Datei");
    }
    if (typ.equals("APERAK")
        && nachrichten.stream()
                .filter(eintrag -> eintrag.dokumentenname().equals(Optional.of("313")))
                .count()
            > 1) {
      return Optional.of("mehrere APERAK mit BGM 313 in einer Datei");
    }
    return Optional.empty();
  }
}
