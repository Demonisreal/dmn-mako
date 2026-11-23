package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import java.util.UUID;

public record Marktlokation(UUID id, String malo, String netzbetreiber, Messtechnik messtechnik) {}
