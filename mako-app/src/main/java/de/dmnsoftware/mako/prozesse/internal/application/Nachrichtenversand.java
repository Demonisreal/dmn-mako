package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.UUID;

public interface Nachrichtenversand {

  UUID anmeldung(Prozess.Beginn prozess, Anmeldung anmeldung);

  UUID beendigungsantwort(Prozess.Ende prozess, String partnervorgang);
}
