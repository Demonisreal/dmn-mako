package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import java.time.Duration;

public record Ersatzgrenzen(int interpolationViertelstunden, Duration vergleichstagBis) {}
