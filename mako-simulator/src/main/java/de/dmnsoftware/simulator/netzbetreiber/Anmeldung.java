package de.dmnsoftware.simulator.netzbetreiber;

import java.time.Instant;
import java.time.LocalDate;

public record Anmeldung(
    String vorgangsnummer,
    String malo,
    LocalDate zuordnungsbeginn,
    String lieferant,
    Instant uebertragungszeitpunkt) {}
