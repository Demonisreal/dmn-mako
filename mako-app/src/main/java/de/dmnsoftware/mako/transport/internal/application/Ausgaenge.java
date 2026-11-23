package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.time.Instant;

public interface Ausgaenge {

  boolean anlegen(DateiZumVersand datei, Instant erzeugtUm);
}
