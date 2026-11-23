package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public record BedingungsId(int nummer) implements Bezug {

  public BedingungsId {
    if (nummer < 1) {
      throw new IllegalArgumentException("Bedingungsnummer muss positiv sein");
    }
  }
}
