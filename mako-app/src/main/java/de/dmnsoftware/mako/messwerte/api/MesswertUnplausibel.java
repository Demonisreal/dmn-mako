package de.dmnsoftware.mako.messwerte.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record MesswertUnplausibel(
    UUID ereignis,
    String mandant,
    long befund,
    Optional<UUID> nachricht,
    String meldepunkt,
    String obis,
    Plausibilitaetsregel regel,
    Instant beginn,
    Instant ende,
    int anzahl,
    Instant erkanntUm,
    boolean geschlossen) {}
