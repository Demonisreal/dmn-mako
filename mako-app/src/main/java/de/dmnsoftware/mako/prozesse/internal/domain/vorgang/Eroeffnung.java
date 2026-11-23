package de.dmnsoftware.mako.prozesse.internal.domain.vorgang;

import java.util.List;

public record Eroeffnung<V>(V vorgang, List<Aktion> aktionen) {

  public Eroeffnung {
    aktionen = List.copyOf(aktionen);
  }
}
