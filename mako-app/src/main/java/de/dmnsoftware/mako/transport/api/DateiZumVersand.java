package de.dmnsoftware.mako.transport.api;

import java.util.UUID;

public record DateiZumVersand(
    UUID auftrag, String mandant, String empfaenger, String dateiname, byte[] inhalt) {}
