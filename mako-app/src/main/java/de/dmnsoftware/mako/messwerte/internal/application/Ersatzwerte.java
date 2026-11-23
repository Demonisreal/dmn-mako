package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import java.time.Instant;
import java.util.List;

public interface Ersatzwerte {

  int anlegen(Zeitreihe zeitreihe, long befund, List<Ersatzwert> werte, Instant jetzt);
}
