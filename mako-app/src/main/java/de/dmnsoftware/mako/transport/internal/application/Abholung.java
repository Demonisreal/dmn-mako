package de.dmnsoftware.mako.transport.internal.application;

import java.util.Optional;

public record Abholung(String datei, String quelle, long groesse, Optional<byte[]> inhalt) {}
