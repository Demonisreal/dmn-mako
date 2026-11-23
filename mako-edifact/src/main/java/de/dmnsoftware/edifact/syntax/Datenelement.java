package de.dmnsoftware.edifact.syntax;

import java.util.Arrays;
import java.util.List;

public record Datenelement(List<String> komponenten) {

  public static final Datenelement LEER = new Datenelement(List.of(""));

  public Datenelement {
    komponenten = List.copyOf(komponenten);
    if (komponenten.isEmpty()) {
      throw new IllegalArgumentException("Ein Datenelement hat mindestens eine Komponente");
    }
  }

  public static Datenelement of(String... komponenten) {
    return new Datenelement(Arrays.asList(komponenten));
  }

  public String komponente(int index) {
    return index < komponenten.size() ? komponenten.get(index) : "";
  }

  public boolean istLeer() {
    return komponenten.stream().allMatch(String::isEmpty);
  }

  public Datenelement gekuerzt() {
    int ende = komponenten.size();
    while (ende > 1 && komponenten.get(ende - 1).isEmpty()) {
      ende--;
    }
    return ende == komponenten.size() ? this : new Datenelement(komponenten.subList(0, ende));
  }
}
