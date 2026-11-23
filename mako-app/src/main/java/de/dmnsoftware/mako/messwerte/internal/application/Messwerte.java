package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Vorwert;
import de.dmnsoftware.mako.messwerte.internal.domain.version.Wertversion;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface Messwerte {

  void anhaengen(
      Zeitreihe zeitreihe, long lieferung, Instant version, List<Viertelstundenwert> werte);

  List<Wertversion> versionen(long zeitreihe, Zeitraum zeitraum);

  List<Viertelstundenwert> aktuelle(long zeitreihe, Zeitraum zeitraum);

  boolean zaehlerstandAnlegen(Zeitreihe zeitreihe, long lieferung, Zaehlerstand stand);

  Optional<Vorwert> gueltigerStand(long zeitreihe, Instant zeitpunkt);

  List<Vorwert> vorwerte(long zeitreihe, Instant vor, int anzahl);

  boolean energiemengeAnlegen(Zeitreihe zeitreihe, long lieferung, Energiemenge menge);

  Optional<Bestandsmenge> gueltigeMenge(long zeitreihe, Zeitraum zeitraum);

  void zusatzangabenAnlegen(Zeitreihe zeitreihe, long lieferung, List<Zusatzangabe> angaben);

  void stornieren(long lieferung);
}
