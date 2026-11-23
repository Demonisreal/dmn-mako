package de.dmnsoftware.simulator.schale;

import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Anlass;
import java.time.Instant;
import java.util.Optional;

record Anmeldekontext(
    String datenaustauschreferenz,
    Instant erstellt,
    String nachrichtenreferenz,
    String dokumentennummer,
    String vorgangsnummer,
    Anlass anlass,
    Optional<Utilmd.Name> kunde,
    Optional<String> produktcode) {}
