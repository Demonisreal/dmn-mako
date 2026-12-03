package de.dmnsoftware.mako.edifact.api;

import java.time.Instant;
import java.util.UUID;

public record NachrichtVersendet(
    UUID auftrag,
    String mandant,
    UUID interchange,
    String datenaustauschreferenz,
    String dateiname,
    Instant versendetUm) {}
