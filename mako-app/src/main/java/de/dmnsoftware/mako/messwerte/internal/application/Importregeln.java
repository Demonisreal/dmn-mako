package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.Duration;
import java.time.Period;

public record Importregeln(
    Duration stornoWartezeit,
    Period partitionenZurueck,
    Period partitionenVoraus,
    Duration lueckenFenster) {}
