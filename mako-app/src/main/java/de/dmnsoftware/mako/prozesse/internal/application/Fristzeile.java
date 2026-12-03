package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record Fristzeile(
    UUID id,
    UUID vorgang,
    Fristart art,
    boolean erinnert,
    Optional<Instant> faelligUm,
    Optional<Instant> erinnernUm) {}
