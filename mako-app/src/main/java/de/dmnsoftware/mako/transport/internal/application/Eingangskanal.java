package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.Kanal;

public record Eingangskanal(String mandant, Kanal kanal) {}
