package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.Optional;

public record Bedingung(
    BedingungsId id,
    Wirkung wirkung,
    Pruefbarkeit pruefbarkeit,
    Optional<Verstossangabe> verstoss,
    Optional<Praedikat> praedikat,
    Optional<Praedikat> waechter,
    String beschreibung,
    String fundstelle) {}
