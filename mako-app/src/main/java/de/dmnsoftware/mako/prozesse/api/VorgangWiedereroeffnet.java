package de.dmnsoftware.mako.prozesse.api;

import java.time.Instant;
import java.util.UUID;

public record VorgangWiedereroeffnet(
    UUID ereignis, String mandant, UUID vorgang, Vorgangsart art, String malo, Instant zeitpunkt) {}
