package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class Ersatzwertbildung {

  private final Ersatzgrenzen grenzen;

  public Ersatzwertbildung(Ersatzgrenzen grenzen) {
    this.grenzen = grenzen;
  }

  public List<Ersatzwert> bilden(
      Zeitraum luecke,
      Optional<BigDecimal> davor,
      Optional<BigDecimal> danach,
      Map<Instant, BigDecimal> vergleichswerte) {
    int anzahl = luecke.viertelstunden();
    List<BigDecimal> interpoliert =
        davor.isPresent() && danach.isPresent()
            ? Interpolation.werte(davor.get(), danach.get(), anzahl)
            : List.of();
    var ersatz = new ArrayList<Ersatzwert>();
    if (anzahl <= grenzen.interpolationViertelstunden()) {
      for (int k = 0; k < interpoliert.size(); k++) {
        ersatz.add(
            new Ersatzwert(beginn(luecke, k), interpoliert.get(k), Ersatzverfahren.INTERPOLATION));
      }
      return ersatz;
    }
    if (Duration.between(luecke.beginn(), luecke.ende()).compareTo(grenzen.vergleichstagBis())
        > 0) {
      return List.of();
    }
    for (int k = 0; k < anzahl; k++) {
      var beginn = beginn(luecke, k);
      var vergleich = Vergleichstag.fuer(beginn).map(vergleichswerte::get);
      if (vergleich.isPresent()) {
        ersatz.add(new Ersatzwert(beginn, vergleich.get(), Ersatzverfahren.VERGLEICHSTAG));
      } else if (!interpoliert.isEmpty()) {
        ersatz.add(new Ersatzwert(beginn, interpoliert.get(k), Ersatzverfahren.INTERPOLATION));
      }
    }
    return ersatz;
  }

  private static Instant beginn(Zeitraum luecke, int viertelstunde) {
    return luecke.beginn().plus(Zeitraum.VIERTELSTUNDE.multipliedBy(viertelstunde));
  }
}
