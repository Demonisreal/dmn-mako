package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record Neuerposten(
    String mandant,
    UUID nachricht,
    UUID interchange,
    String pruefidentifikator,
    Optional<Abweisungsgrund> abgewiesen,
    Instant angelegtUm) {}
