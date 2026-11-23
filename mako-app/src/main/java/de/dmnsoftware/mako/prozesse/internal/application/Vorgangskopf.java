package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public record Vorgangskopf(
    UUID id,
    String mandant,
    Vorgangsart art,
    Marktlokation marktlokation,
    String gegenpartei,
    String vorgangsnummer,
    Instant angelegtUm,
    Optional<String> kundennummer,
    Optional<LocalDate> vertragsbindungBis) {}
