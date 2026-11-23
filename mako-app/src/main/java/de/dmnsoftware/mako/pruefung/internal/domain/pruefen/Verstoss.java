package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import java.util.Optional;

public record Verstoss(
    Verstossart art,
    int geschaeftsvorfall,
    Fehlerort ort,
    Optional<BedingungsId> bedingung,
    String fundstelle) {}
