package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import java.time.LocalDate;
import java.util.Optional;

public record Anmeldung(
    String malo,
    String netzbetreiber,
    LocalDate zuordnungsbeginn,
    Wechselgrund grund,
    Kundenart kundenart,
    String kundennummer,
    Utilmd.Name kunde,
    Utilmd.Anschrift korrespondenzanschrift,
    Optional<LocalDate> vertragsbindungBis,
    String bilanzkreis) {}
