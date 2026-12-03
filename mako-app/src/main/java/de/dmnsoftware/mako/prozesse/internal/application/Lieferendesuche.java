package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface Lieferendesuche {

  Optional<UUID> zuordenbar(String mandant, String malo, String netzbetreiber, LocalDate ende);
}
