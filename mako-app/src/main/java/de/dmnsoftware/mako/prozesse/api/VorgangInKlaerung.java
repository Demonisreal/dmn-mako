package de.dmnsoftware.mako.prozesse.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record VorgangInKlaerung(
    UUID ereignis,
    String mandant,
    UUID vorgang,
    Klaerungsgrund grund,
    Prioritaet prioritaet,
    Optional<String> code,
    Instant zeitpunkt,
    Optional<VorgangAbgeschlossen> abschluss,
    Optional<VorgangWiedereroeffnet> wiedereroeffnung) {}
