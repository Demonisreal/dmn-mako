package de.dmnsoftware.mako.prozesse.internal.domain.frist;

import java.time.Instant;
import java.time.Year;
import java.util.Optional;

public sealed interface Fristergebnis {

  record Faellig(Instant faelligUm, Optional<Instant> erinnernUm) implements Fristergebnis {}

  record KalenderLuecke(Year jahr) implements Fristergebnis {}
}
