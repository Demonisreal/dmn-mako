package de.dmnsoftware.mako.edifact.api;

import java.util.UUID;

public record InterchangeAbgebrochen(
    UUID interchange, UUID eingang, String mandant, String grund) {}
