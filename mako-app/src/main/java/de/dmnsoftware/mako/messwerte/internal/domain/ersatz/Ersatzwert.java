package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import java.math.BigDecimal;
import java.time.Instant;

public record Ersatzwert(Instant beginn, BigDecimal wert, Ersatzverfahren verfahren) {}
