package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.List;

public record Segmentbaum(
    Migstruktur struktur, Gruppeninstanz wurzel, List<Strukturbefund> befunde) {

  public Segmentbaum {
    befunde = List.copyOf(befunde);
  }

  public boolean fehlerfrei() {
    return befunde.isEmpty();
  }
}
