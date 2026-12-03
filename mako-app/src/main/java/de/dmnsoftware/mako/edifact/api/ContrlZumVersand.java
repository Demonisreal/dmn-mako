package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Contrl;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ContrlZumVersand(UUID auftrag, String mandant, Umschlag umschlag, String edifact)
    implements NachrichtZumVersand {

  public static ContrlZumVersand aus(
      UUID auftrag, String mandant, Umschlag umschlag, Contrl contrl, Instant erstellt) {
    return new ContrlZumVersand(
        auftrag,
        mandant,
        umschlag,
        NachrichtZumVersand.schreiben(umschlag, List.of(contrl), erstellt));
  }

  public Contrl contrl() {
    return (Contrl) nachrichten().getFirst();
  }
}
