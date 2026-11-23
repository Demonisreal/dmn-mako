package de.dmnsoftware.mako.transport.api;

import java.util.Set;

public record Kanal(String name, Set<String> absender) {

  public Kanal {
    absender = Set.copyOf(absender);
  }
}
