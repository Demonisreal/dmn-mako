package de.dmnsoftware.mako.messwerte.api;

import java.time.Instant;
import java.util.Optional;

public record ImportierteZeitreihe(
    String obis,
    Optional<String> geraet,
    Instant beginn,
    Instant ende,
    int anzahl,
    boolean aktuell) {}
