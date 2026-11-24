package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ApiAnfragen {

  record ApiAnfrage(UUID vorgang, String fingerabdruck) {}

  Optional<ApiAnfrage> zumSchluessel(String schluessel);

  void merken(String schluessel, String fingerabdruck, UUID vorgang, Instant jetzt);

  int aufraeumen(Instant vor);
}
