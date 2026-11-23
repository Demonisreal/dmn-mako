package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public record Beendigungsanfrage(
    Instant eingegangenUm,
    LocalDate uebertragungstagAnmeldung,
    LocalDate zuordnungsbeginn,
    Optional<LocalDate> vertragsbindungBis,
    Messtechnik messtechnik) {}
