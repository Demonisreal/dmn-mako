package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;

public record Zeitreihe(long id, Zeitreihenschluessel schluessel, String einheit) {}
