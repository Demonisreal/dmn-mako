package de.dmnsoftware.mako.edifact.api;

import java.time.Instant;
import java.util.UUID;

public record InterchangeAbgebrochen(
    UUID interchange, UUID eingang, String mandant, Instant empfangenUm, Abbruchgrund grund) {}
