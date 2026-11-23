package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.LocalDate;
import java.util.Optional;

public record Anmeldung(
    String malo,
    String netzbetreiber,
    LocalDate zuordnungsbeginn,
    String kundennummer,
    String kundenname,
    Optional<LocalDate> vertragsbindungBis,
    String bilanzkreis) {}
