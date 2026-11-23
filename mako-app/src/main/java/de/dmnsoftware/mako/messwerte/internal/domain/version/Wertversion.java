package de.dmnsoftware.mako.messwerte.internal.domain.version;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Wertversion(
    Instant beginn,
    Instant version,
    Messwertstatus status,
    BigDecimal wert,
    long lieferung,
    UUID nachricht) {}
