package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.PLAUSIBILISIERUNGSHINWEIS;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class Ruecklauf {

  private static final String REALER_ZAEHLERUEBERLAUF = "Z85";

  private Ruecklauf() {}

  static Optional<Befund> pruefen(long lieferung, Zaehlerstand neu, Optional<Vorwert> vorwert) {
    if (vorwert.isEmpty()
        || neu.wert().compareTo(vorwert.get().stand().wert()) >= 0
        || neu.aenderungszeitpunkt().isPresent()
        || erklaert(neu)) {
      return Optional.empty();
    }
    var alt = vorwert.get();
    return Optional.of(
        new Befund(
            Plausibilitaetsregel.RUECKLAUF,
            alt.stand().zeitpunkt(),
            neu.zeitpunkt(),
            1,
            Map.of(
                "vorwert", alt.stand().wert().toPlainString(),
                "neuerStand", neu.wert().toPlainString()),
            List.of(lieferung, alt.lieferung())));
  }

  private static boolean erklaert(Zaehlerstand neu) {
    return neu.zusatzangaben().stream()
        .anyMatch(angabe ->
            angabe.kategorie().equals(PLAUSIBILISIERUNGSHINWEIS)
                && angabe.code().equals(REALER_ZAEHLERUEBERLAUF));
  }
}
