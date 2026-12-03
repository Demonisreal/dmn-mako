package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.Instant;
import java.util.UUID;

public interface Eingaenge {

  boolean erstmals(UUID nachricht, String vorgangsnummer, Instant jetzt);
}
