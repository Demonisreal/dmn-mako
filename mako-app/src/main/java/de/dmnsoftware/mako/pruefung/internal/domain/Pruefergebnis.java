package de.dmnsoftware.mako.pruefung.internal.domain;

import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.NichtGeprueft;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Verstoss;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record Pruefergebnis(
    UUID id,
    String mandant,
    UUID interchange,
    Optional<UUID> nachricht,
    String nachrichtentyp,
    Optional<LocalDate> formatversion,
    Optional<String> regelstand,
    Ergebnis ergebnis,
    List<Verstoss> verstoesse,
    List<NichtGeprueft> nichtGeprueft,
    Instant empfangenUm,
    Instant geprueftUm) {

  public enum Ergebnis {
    VERARBEITBAR,
    AHB_FEHLER,
    SYNTAXFEHLER,
    KLAERUNG
  }

  public Pruefergebnis {
    verstoesse = List.copyOf(verstoesse);
    nichtGeprueft = List.copyOf(nichtGeprueft);
  }
}
