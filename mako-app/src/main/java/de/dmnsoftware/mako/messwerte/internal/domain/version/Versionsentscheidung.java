package de.dmnsoftware.mako.messwerte.internal.domain.version;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public sealed interface Versionsentscheidung {

  record Neu() implements Versionsentscheidung {}

  record Korrektur(List<Instant> ohneKorrekturgrund) implements Versionsentscheidung {

    public Korrektur {
      ohneKorrekturgrund = List.copyOf(ohneKorrekturgrund);
    }
  }

  record VerspaeteteVersion(
      List<Instant> nachtraeglichUnzulaessig, List<Instant> ohneKorrekturgrund)
      implements Versionsentscheidung {

    public VerspaeteteVersion {
      nachtraeglichUnzulaessig = List.copyOf(nachtraeglichUnzulaessig);
      ohneKorrekturgrund = List.copyOf(ohneKorrekturgrund);
    }
  }

  record Dublette(long lieferung, UUID nachricht) implements Versionsentscheidung {}

  record Widerspruch(UUID bezugsnachricht) implements Versionsentscheidung {}

  record Unzulaessig(UUID bezugsnachricht, Instant beginn) implements Versionsentscheidung {}

  static Optional<Versionsentscheidung> fuerGanzeLieferung(List<Versionsentscheidung> teile) {
    var widerspruch = teile.stream().filter(Widerspruch.class::isInstance).findFirst();
    if (widerspruch.isPresent()) {
      return widerspruch;
    }
    var dubletten =
        teile.stream().filter(Dublette.class::isInstance).map(Dublette.class::cast).toList();
    if (!dubletten.isEmpty()) {
      return dubletten.size() == teile.size()
          ? Optional.of(dubletten.getFirst())
          : Optional.of(new Widerspruch(dubletten.getFirst().nachricht()));
    }
    return teile.stream().filter(Unzulaessig.class::isInstance).findFirst();
  }
}
