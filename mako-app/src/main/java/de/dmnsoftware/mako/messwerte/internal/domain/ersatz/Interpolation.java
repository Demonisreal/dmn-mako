package de.dmnsoftware.mako.messwerte.internal.domain.ersatz;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

final class Interpolation {

  private Interpolation() {}

  static List<BigDecimal> werte(BigDecimal davor, BigDecimal danach, int anzahl) {
    var skala = Math.max(davor.scale(), danach.scale());
    var schritte = BigDecimal.valueOf(anzahl + 1L);
    var werte = new ArrayList<BigDecimal>(anzahl);
    for (int k = 1; k <= anzahl; k++) {
      var anteil =
          danach
              .subtract(davor)
              .multiply(BigDecimal.valueOf(k))
              .divide(schritte, skala, RoundingMode.HALF_EVEN);
      werte.add(davor.add(anteil));
    }
    return werte;
  }
}
