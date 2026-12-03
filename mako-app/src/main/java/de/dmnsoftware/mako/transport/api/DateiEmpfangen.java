package de.dmnsoftware.mako.transport.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record DateiEmpfangen(
    UUID eingang,
    String mandant,
    Instant empfangenUm,
    long groesse,
    String sha256,
    Optional<Kanal> kanal) {

  public DateiEmpfangen(
      UUID eingang, String mandant, Instant empfangenUm, long groesse, String sha256) {
    this(eingang, mandant, empfangenUm, groesse, sha256, Optional.empty());
  }
}
