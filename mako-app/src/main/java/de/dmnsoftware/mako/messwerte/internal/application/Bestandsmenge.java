package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;

public record Bestandsmenge(long lieferung, Energiemenge menge) {}
