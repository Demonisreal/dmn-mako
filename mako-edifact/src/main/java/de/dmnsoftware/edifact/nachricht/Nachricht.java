package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;

public sealed interface Nachricht permits Utilmd, Mscons, Aperak, Contrl {

  Nachrichtenkopf kopf();
}
