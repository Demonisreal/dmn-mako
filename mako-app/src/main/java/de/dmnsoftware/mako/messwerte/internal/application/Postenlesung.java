package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;

public record Postenlesung(Posten posten, Leseergebnis lesung) {}
