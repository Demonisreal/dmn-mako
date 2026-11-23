package de.dmnsoftware.mako.pruefung.internal.domain;

import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Frist;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record Antwortzeile(
    UUID id,
    String mandant,
    UUID pruefergebnis,
    Optional<UUID> auftrag,
    Art art,
    Optional<String> vorgangsnummer,
    List<String> fehlercodes,
    Frist frist,
    Optional<Klaerungsgrund> klaerung,
    Instant erzeugtUm) {

  public enum Art {
    CONTRL,
    APERAK_312,
    APERAK_313,
    KLAERUNG
  }

  public Antwortzeile {
    fehlercodes = List.copyOf(fehlercodes);
  }
}
