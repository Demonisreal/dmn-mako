package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungskopf;
import java.time.Instant;
import java.util.Optional;

public record NeueLieferung(
    Lieferungskopf kopf,
    Optional<String> meldepunkt,
    String art,
    String status,
    Optional<Abweisungsgrund> grund,
    String inhaltSha256,
    Instant importiertUm) {}
