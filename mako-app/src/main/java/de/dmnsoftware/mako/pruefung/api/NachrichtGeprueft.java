package de.dmnsoftware.mako.pruefung.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record NachrichtGeprueft(
    UUID pruefergebnis,
    UUID nachricht,
    UUID interchange,
    String mandant,
    String typ,
    LocalDate formatversion,
    Instant empfangenUm,
    List<VerarbeitbarerGeschaeftsvorfall> verarbeitbar) {

  public NachrichtGeprueft {
    verarbeitbar = List.copyOf(verarbeitbar);
  }
}
