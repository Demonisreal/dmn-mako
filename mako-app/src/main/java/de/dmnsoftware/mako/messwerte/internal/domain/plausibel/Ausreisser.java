package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class Ausreisser {

  private Ausreisser() {}

  static Optional<Befund> pruefen(
      long lieferung, List<Viertelstundenwert> werte, Schwellen schwellen) {
    if (werte.size() < schwellen.ausreisserMindestwerte()) {
      return Optional.empty();
    }
    var median = median(werte.stream().map(Viertelstundenwert::wert).sorted().toList());
    var grenze = median.multiply(schwellen.ausreisserFaktor());
    var ausreisser =
        werte.stream()
            .filter(wert -> wert.wert().compareTo(grenze) > 0)
            .filter(
                wert -> wert.wert().subtract(median).compareTo(schwellen.ausreisserAbstand()) > 0)
            .sorted(Comparator.comparing(Viertelstundenwert::beginn))
            .toList();
    if (ausreisser.isEmpty()) {
      return Optional.empty();
    }
    var staerkster =
        ausreisser.stream().max(Comparator.comparing(Viertelstundenwert::wert)).orElseThrow();
    return Optional.of(
        new Befund(
            Plausibilitaetsregel.AUSREISSER,
            ausreisser.getFirst().beginn(),
            ausreisser.getLast().ende(),
            ausreisser.size(),
            Map.of(
                "median", median.toPlainString(),
                "faktor", schwellen.ausreisserFaktor().toPlainString(),
                "abstand", schwellen.ausreisserAbstand().toPlainString(),
                "staerksterWert", staerkster.wert().toPlainString(),
                "staerksterBeginn", staerkster.beginn().toString()),
            List.of(lieferung)));
  }

  static BigDecimal median(List<BigDecimal> sortiert) {
    int mitte = sortiert.size() / 2;
    if (sortiert.size() % 2 == 1) {
      return sortiert.get(mitte);
    }
    return sortiert.get(mitte - 1).add(sortiert.get(mitte)).divide(BigDecimal.TWO);
  }
}
