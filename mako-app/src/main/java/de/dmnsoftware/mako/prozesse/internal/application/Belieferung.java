package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public record Belieferung(
    UUID id,
    UUID marktlokation,
    String kundennummer,
    LocalDate beginn,
    Optional<LocalDate> ende,
    Optional<LocalDate> vertragsbindungBis) {}
