package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Utilmd;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UtilmdZumVersand(UUID auftrag, String mandant, Umschlag umschlag, String edifact)
    implements NachrichtZumVersand {

  public static UtilmdZumVersand aus(
      UUID auftrag, String mandant, Umschlag umschlag, Utilmd utilmd, Instant erstellt) {
    return new UtilmdZumVersand(
        auftrag,
        mandant,
        umschlag,
        NachrichtZumVersand.schreiben(umschlag, List.of(utilmd), erstellt));
  }

  public Utilmd utilmd() {
    return (Utilmd) nachrichten().getFirst();
  }
}
