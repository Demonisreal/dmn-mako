package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalform;

public record Statusangabe(Status status, Normalform form, String ausdruck) {}
