package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import java.util.List;
import java.util.UUID;

public record GeleseneNachricht(
    UUID nachricht,
    int position,
    Nachrichtenkennung kennung,
    String referenz,
    List<GelesenerGeschaeftsvorfall> geschaeftsvorfaelle) {}
