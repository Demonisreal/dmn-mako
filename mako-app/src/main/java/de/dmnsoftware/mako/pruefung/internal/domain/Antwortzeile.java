package de.dmnsoftware.mako.pruefung.internal.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record Antwortzeile(
    UUID id,
    String mandant,
    UUID pruefergebnis,
    UUID auftrag,
    Art art,
    Optional<String> vorgangsnummer,
    List<String> fehlercodes,
    Instant faelligBis,
    Instant erzeugtUm) {

  public enum Art {
    CONTRL,
    APERAK_312,
    APERAK_313
  }

  public Antwortzeile {
    fehlercodes = List.copyOf(fehlercodes);
  }
}
