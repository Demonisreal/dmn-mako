package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import java.util.UUID;

public interface Nachrichten {

  Nachrichtenrohling rohling(String mandant, UUID nachricht);
}
