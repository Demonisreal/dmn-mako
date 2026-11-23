package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Utilmd;
import java.util.UUID;

public record UtilmdZumVersand(UUID auftrag, String mandant, Umschlag umschlag, Utilmd utilmd)
    implements NachrichtZumVersand {}
