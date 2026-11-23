package de.dmnsoftware.mako.edifact.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InterchangeGelesen(
    UUID interchange,
    UUID eingang,
    String mandant,
    Instant empfangenUm,
    Unb.Gelesen unb,
    boolean dublette,
    List<GeleseneNachricht> nachrichten) {}
