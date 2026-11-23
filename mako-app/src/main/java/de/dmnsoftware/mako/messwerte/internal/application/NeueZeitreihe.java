package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;

public record NeueZeitreihe(Zeitreihenschluessel schluessel, String einheit) {}
