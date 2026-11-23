package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Contrl;
import java.util.UUID;

public record ContrlZumVersand(UUID auftrag, String mandant, Umschlag umschlag, Contrl contrl)
    implements NachrichtZumVersand {}
