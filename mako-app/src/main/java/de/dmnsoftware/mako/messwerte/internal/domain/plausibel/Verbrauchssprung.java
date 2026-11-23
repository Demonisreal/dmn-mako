package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import de.dmnsoftware.kalender.Stromtag;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class Verbrauchssprung {

  private Verbrauchssprung() {}

  static Optional<Befund> pruefen(
      long lieferung, Zaehlerstand neu, List<Vorwert> vorwerte, Schwellen schwellen) {
    if (vorwerte.size() < 2) {
      return Optional.empty();
    }
    var vorwert = vorwerte.get(0);
    var vorVorwert = vorwerte.get(1);
    var verbrauch = neu.wert().subtract(vorwert.stand().wert());
    var tage = tage(vorwert.stand().zeitpunkt(), neu.zeitpunkt());
    var vorher = vorwert.stand().wert().subtract(vorVorwert.stand().wert());
    var tageVorher = tage(vorVorwert.stand().zeitpunkt(), vorwert.stand().zeitpunkt());
    var ueberFaktor =
        verbrauch
                .multiply(tageVorher)
                .compareTo(schwellen.sprungFaktor().multiply(vorher).multiply(tage))
            > 0;
    var ueberAbstand = verbrauch.compareTo(schwellen.sprungAbstand().multiply(tage)) > 0;
    if (!ueberFaktor || !ueberAbstand) {
      return Optional.empty();
    }
    return Optional.of(
        new Befund(
            Plausibilitaetsregel.VERBRAUCHSSPRUNG,
            vorwert.stand().zeitpunkt(),
            neu.zeitpunkt(),
            1,
            Map.of(
                "verbrauchJeTag", jeTag(verbrauch, tage),
                "vorherJeTag", jeTag(vorher, tageVorher),
                "faktor", schwellen.sprungFaktor().toPlainString(),
                "abstand", schwellen.sprungAbstand().toPlainString()),
            List.of(lieferung, vorwert.lieferung(), vorVorwert.lieferung())));
  }

  static BigDecimal tage(Instant von, Instant bis) {
    var tage = ChronoUnit.DAYS.between(Stromtag.von(von).datum(), Stromtag.von(bis).datum());
    return BigDecimal.valueOf(Math.max(1, tage));
  }

  private static String jeTag(BigDecimal menge, BigDecimal tage) {
    return menge.divide(tage, 3, RoundingMode.HALF_EVEN).toPlainString();
  }
}
