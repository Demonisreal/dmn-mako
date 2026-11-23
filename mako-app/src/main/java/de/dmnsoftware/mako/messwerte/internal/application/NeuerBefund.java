package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Befund;
import java.time.Instant;
import java.util.Optional;

public record NeuerBefund(
    Zeitreihe zeitreihe, Optional<Long> lieferung, Befund befund, Instant erkanntUm) {}
