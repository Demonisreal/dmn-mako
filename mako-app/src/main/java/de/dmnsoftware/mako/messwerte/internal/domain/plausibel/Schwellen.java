package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import java.math.BigDecimal;

public record Schwellen(
    BigDecimal ausreisserFaktor,
    BigDecimal ausreisserAbstand,
    int ausreisserMindestwerte,
    BigDecimal sprungFaktor,
    BigDecimal sprungAbstand) {}
