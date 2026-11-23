package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import java.util.Optional;

public record NichtGeprueft(
    int geschaeftsvorfall, Optional<BedingungsId> bedingung, String ort, String grund) {}
