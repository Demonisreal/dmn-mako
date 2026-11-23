package de.dmnsoftware.mako.transport.api;

import java.time.Instant;
import java.util.UUID;

public record DateiVersendet(UUID auftrag, String mandant, String dateiname, Instant versendetUm) {}
