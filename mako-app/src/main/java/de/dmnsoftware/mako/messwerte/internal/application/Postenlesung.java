package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import java.util.Optional;

public record Postenlesung(
    Posten posten, Leseergebnis lesung, Optional<RuntimeException> programmfehler) {

  public Postenlesung(Posten posten, Leseergebnis lesung) {
    this(posten, lesung, Optional.empty());
  }

  public static Postenlesung programmfehler(Posten posten, RuntimeException fehler) {
    return new Postenlesung(
        posten,
        new Leseergebnis.Unverwertbar(Abweisungsgrund.TECHNISCH, fehler.toString()),
        Optional.of(fehler));
  }
}
