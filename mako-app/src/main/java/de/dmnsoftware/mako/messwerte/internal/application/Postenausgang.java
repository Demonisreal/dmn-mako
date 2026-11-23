package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import java.time.Instant;
import java.util.Optional;

public sealed interface Postenausgang {

  record Erledigt(long lieferung) implements Postenausgang {}

  record Dublette(long lieferung) implements Postenausgang {}

  record Abgewiesen(Abweisungsgrund grund, Optional<Long> lieferung) implements Postenausgang {}

  record Zurueckgestellt(Instant faelligUm) implements Postenausgang {}

  record Gescheitert(String grund, Instant faelligUm) implements Postenausgang {}

  record Fehlgeschlagen() implements Postenausgang {}
}
