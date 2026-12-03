package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Contrl;
import java.time.Instant;
import java.util.UUID;

public record ContrlEmpfangen(
    UUID interchange,
    String mandant,
    UUID auftrag,
    String datenaustauschreferenz,
    Contrl.Aktion aktion,
    Instant empfangenUm) {}
