package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import java.time.Instant;
import java.util.UUID;

public record Lieferungskopf(
    String mandant,
    UUID nachricht,
    UUID interchange,
    String pruefidentifikator,
    String absender,
    String dokumentennummer,
    Instant version) {}
