package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.nachricht.Aperak;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AntwortdateiZumVersand(
    UUID auftrag, String mandant, Umschlag umschlag, String edifact)
    implements NachrichtZumVersand {

  public static AntwortdateiZumVersand aus(
      UUID auftrag, String mandant, Umschlag umschlag, List<Aperak> aperaks, Instant erstellt) {
    return new AntwortdateiZumVersand(
        auftrag, mandant, umschlag, NachrichtZumVersand.schreiben(umschlag, aperaks, erstellt));
  }

  public List<Aperak> aperaks() {
    return nachrichten().stream().map(Aperak.class::cast).toList();
  }
}
