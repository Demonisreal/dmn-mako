package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;

public record Vorwert(long lieferung, Zaehlerstand stand) {}
