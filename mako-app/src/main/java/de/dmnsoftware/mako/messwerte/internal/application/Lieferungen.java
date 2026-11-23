package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface Lieferungen {

  Optional<Long> anlegen(NeueLieferung lieferung);

  Optional<Bestandslieferung> zumDokument(String mandant, String absender, String dokumentennummer);

  void zuordnen(List<Abschnitt> abschnitte);

  List<Abschnitt> ueberschneidend(long zeitreihe, Zeitraum zeitraum);

  void stornieren(long lieferung, long storno);

  List<Abdeckung> abdeckung(String mandant, Instant endeNach);
}
