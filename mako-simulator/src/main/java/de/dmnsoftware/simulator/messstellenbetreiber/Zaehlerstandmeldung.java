package de.dmnsoftware.simulator.messstellenbetreiber;

import java.math.BigDecimal;
import java.time.Instant;

public record Zaehlerstandmeldung(
    String lieferant, String malo, String melo, Instant ablesung, BigDecimal stand) {}
