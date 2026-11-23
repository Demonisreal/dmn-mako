package de.dmnsoftware.mako.transport.api;

import java.time.Instant;
import java.util.UUID;

public record DateiAbgewiesen(
    UUID ereignis,
    UUID eingang,
    String mandant,
    String kanal,
    String quelle,
    long groesse,
    Instant abgewiesenUm) {}
