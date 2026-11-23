package de.dmnsoftware.mako.messwerte.api;

import java.util.UUID;

public interface Wiedervorlage {

  boolean erneutVerarbeiten(String mandant, UUID nachricht);
}
