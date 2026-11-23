package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public record Zeitbaustein(int nummer) implements Bezug {

  public Zeitbaustein {
    if (nummer < 1) {
      throw new IllegalArgumentException("Nummer des Zeitbausteins muss positiv sein");
    }
  }
}
