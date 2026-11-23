package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.Optional;

public record Bereich(Art art, Optional<String> gruppe) {

  public static final Bereich VORGANG = new Bereich(Art.VORGANG, Optional.empty());
  public static final Bereich NACHRICHT = new Bereich(Art.NACHRICHT, Optional.empty());

  public enum Art {
    VORGANG,
    DIESE,
    VORFAHR_SONST_NACHRICHT,
    IRGENDEINE,
    KEINE,
    DASSELBE_SEGMENT,
    NACHRICHT,
    UEBERTRAGUNGSDATEI
  }
}
