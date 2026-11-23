package de.dmnsoftware.mako.prozesse.api;

import java.time.Instant;
import java.util.UUID;

public record FristAbgelaufen(
    UUID ereignis,
    String mandant,
    UUID vorgang,
    UUID frist,
    Fristart art,
    Instant faelligUm,
    boolean eigenePflicht) {}
