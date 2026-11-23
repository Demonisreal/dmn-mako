package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;

public record Abschnitt(
    String mandant, long lieferung, long zeitreihe, Zeitraum zeitraum, int anzahl) {}
