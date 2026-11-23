package de.dmnsoftware.mako.edifact.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record InterchangeUnlesbar(
    UUID interchange,
    UUID eingang,
    String mandant,
    Instant empfangenUm,
    Unb unb,
    List<Syntaxbefund> befunde,
    Optional<String> nachrichtentyp) {

  public InterchangeUnlesbar(
      UUID interchange,
      UUID eingang,
      String mandant,
      Instant empfangenUm,
      Unb unb,
      List<Syntaxbefund> befunde) {
    this(interchange, eingang, mandant, empfangenUm, unb, befunde, Optional.empty());
  }
}
