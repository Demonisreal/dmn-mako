package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public record Anmeldestand(
    UUID id,
    String malo,
    LocalDate zuordnungsbeginn,
    Stand stand,
    Optional<Ablehnung> ablehnung,
    Instant geaendertUm) {

  public enum Stand {
    ANGELEGT,
    GESENDET,
    ANERKANNT,
    BESTAETIGT,
    ABGELEHNT,
    ABGEWIESEN,
    IN_KLAERUNG
  }

  public record Ablehnung(String code) {}
}
