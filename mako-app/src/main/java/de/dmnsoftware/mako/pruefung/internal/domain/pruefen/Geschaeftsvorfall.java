package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import java.util.Optional;

public record Geschaeftsvorfall(
    int position,
    Optional<String> vorgangsnummer,
    Optional<String> pruefidentifikator,
    Gruppeninstanz instanz) {}
