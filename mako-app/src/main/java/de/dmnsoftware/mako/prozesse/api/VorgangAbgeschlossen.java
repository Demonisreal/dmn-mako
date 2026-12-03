package de.dmnsoftware.mako.prozesse.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record VorgangAbgeschlossen(
    UUID ereignis,
    String mandant,
    UUID vorgang,
    Vorgangsart art,
    String malo,
    Vorgangsergebnis ergebnis,
    Optional<String> grundcode,
    Instant zeitpunkt) {}
