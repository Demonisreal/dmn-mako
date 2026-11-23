package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.util.List;
import java.util.Optional;

public record Pruefschablone(
    String typ,
    Pruefidentifikator pid,
    String name,
    List<Gruppenregel> gruppen,
    List<Segmentregel> segmente) {

  public Pruefschablone {
    gruppen = List.copyOf(gruppen);
    segmente = List.copyOf(segmente);
  }

  public int zeilen() {
    return gruppen.size()
        + segmente.size()
        + segmente.stream()
            .flatMap(segment -> segment.elemente().stream())
            .mapToInt(Elementregel::zeilen)
            .sum();
  }

  public Optional<Gruppenregel> gruppe(String oeffnet) {
    return gruppen.stream().filter(gruppe -> gruppe.oeffnet().equals(oeffnet)).findFirst();
  }

  public Optional<Segmentregel> segment(String nr) {
    return segmente.stream().filter(segment -> segment.nr().equals(nr)).findFirst();
  }
}
