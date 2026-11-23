package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import de.dmnsoftware.mako.messwerte.api.Messwertart;

public record Zeitreihenschluessel(
    String mandant, Messwertart art, String meldepunkt, String obis, String geraet) {}
