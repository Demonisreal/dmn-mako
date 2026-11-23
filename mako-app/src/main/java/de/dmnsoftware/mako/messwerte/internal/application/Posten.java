package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.Instant;
import java.util.UUID;

public record Posten(
    long id,
    String mandant,
    UUID nachricht,
    UUID interchange,
    String pruefidentifikator,
    int versuche,
    Instant faelligUm,
    Instant angelegtUm) {}
