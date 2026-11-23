package de.dmnsoftware.mako.prozesse.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record VorgangGestartet(
    UUID ereignis,
    String mandant,
    UUID vorgang,
    Vorgangsart art,
    String malo,
    LocalDate zuordnungsbeginn,
    Instant zeitpunkt) {}
