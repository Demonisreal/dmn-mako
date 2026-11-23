package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import java.util.List;
import java.util.Optional;

public sealed interface Antwortentscheidung {

  record ContrlSenden(Contrl contrl) implements Antwortentscheidung {}

  record AperakdateienSenden(Optional<Aperak> fehlermeldung, List<Aperak> anerkennungen)
      implements Antwortentscheidung {

    public AperakdateienSenden {
      anerkennungen = List.copyOf(anerkennungen);
    }
  }

  record KeineAntwort() implements Antwortentscheidung {}
}
