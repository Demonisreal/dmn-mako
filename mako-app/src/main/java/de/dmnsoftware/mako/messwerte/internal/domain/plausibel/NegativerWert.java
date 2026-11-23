package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class NegativerWert {

  private NegativerWert() {}

  static Optional<Befund> imLastgang(long lieferung, List<Viertelstundenwert> werte) {
    var negative =
        werte.stream()
            .filter(wert -> wert.wert().signum() < 0)
            .sorted(Comparator.comparing(Viertelstundenwert::beginn))
            .toList();
    if (negative.isEmpty()) {
      return Optional.empty();
    }
    var kleinster =
        negative.stream().min(Comparator.comparing(Viertelstundenwert::wert)).orElseThrow();
    return Optional.of(
        new Befund(
            Plausibilitaetsregel.NEGATIV,
            negative.getFirst().beginn(),
            negative.getLast().ende(),
            negative.size(),
            Map.of(
                "kleinsterWert", kleinster.wert().toPlainString(),
                "kleinsterBeginn", kleinster.beginn().toString()),
            List.of(lieferung)));
  }

  static Optional<Befund> inDerEnergiemenge(long lieferung, Energiemenge menge) {
    if (menge.wert().signum() >= 0) {
      return Optional.empty();
    }
    return Optional.of(
        new Befund(
            Plausibilitaetsregel.NEGATIV,
            menge.beginn(),
            menge.ende(),
            1,
            Map.of("kleinsterWert", menge.wert().toPlainString()),
            List.of(lieferung)));
  }
}
