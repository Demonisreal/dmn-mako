package de.dmnsoftware.mako.prozesse.internal.domain.nachricht;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import java.time.Instant;

public record Briefkopf(
    MarktpartnerId absender,
    MarktpartnerId empfaenger,
    String dokumentnummer,
    Instant erstelltUm) {}
