package de.dmnsoftware.mako.pruefung.internal.domain.schablone;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalform;

public record Operandangabe(Operand operand, Normalform form, String ausdruck) {}
