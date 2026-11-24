package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.Optional;
import java.util.UUID;

public interface Anmeldestaende {

  Optional<Anmeldestand> zumVorgang(UUID vorgang);
}
