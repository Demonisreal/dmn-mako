package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface Zeitreihen {

  List<Zeitreihe> anlegen(List<NeueZeitreihe> neue, Instant jetzt);

  List<Zeitreihe> sperren(Collection<Long> zeitreihen);

  List<String> mandanten();
}
