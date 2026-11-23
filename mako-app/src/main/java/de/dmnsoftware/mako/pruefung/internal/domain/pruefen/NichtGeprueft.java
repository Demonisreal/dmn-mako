package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;

public record NichtGeprueft(
    int geschaeftsvorfall, BedingungsId bedingung, String ort, String grund) {}
