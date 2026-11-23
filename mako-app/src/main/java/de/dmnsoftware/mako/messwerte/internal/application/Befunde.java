package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.OffenerBefund;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface Befunde {

  Optional<Long> eroeffnen(NeuerBefund befund);

  List<OffenerBefund> offen(long zeitreihe, Set<Plausibilitaetsregel> regeln);

  void schliessen(Collection<Long> befunde, Instant jetzt);
}
