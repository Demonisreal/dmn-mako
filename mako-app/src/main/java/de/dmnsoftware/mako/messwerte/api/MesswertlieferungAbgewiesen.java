package de.dmnsoftware.mako.messwerte.api;

import java.util.Optional;
import java.util.UUID;

public record MesswertlieferungAbgewiesen(
    UUID ereignis,
    String mandant,
    UUID nachricht,
    Abweisungsgrund grund,
    Optional<UUID> bezugsnachricht) {}
