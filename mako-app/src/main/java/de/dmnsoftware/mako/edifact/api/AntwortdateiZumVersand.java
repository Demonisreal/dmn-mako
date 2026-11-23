package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Aperak;
import java.util.List;
import java.util.UUID;

public record AntwortdateiZumVersand(
    UUID auftrag, String mandant, Umschlag umschlag, List<Aperak> aperaks)
    implements NachrichtZumVersand {}
