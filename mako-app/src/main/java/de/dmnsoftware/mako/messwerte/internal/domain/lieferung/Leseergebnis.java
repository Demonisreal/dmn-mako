package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;

public sealed interface Leseergebnis {

  record Gelesen(Lieferung lieferung, String inhaltSha256) implements Leseergebnis {}

  record Unverwertbar(Abweisungsgrund grund, String detail) implements Leseergebnis {}
}
