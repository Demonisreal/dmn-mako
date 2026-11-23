package de.dmnsoftware.mako.messwerte.internal.domain.version;

import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.KORREKTURGRUND;
import static java.util.stream.Collectors.groupingBy;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class Versionsstand {

  private final Map<Instant, List<Wertversion>> jeBeginn;

  public Versionsstand(Collection<Wertversion> versionen) {
    jeBeginn =
        versionen.stream()
            .sorted(Comparator.comparing(Wertversion::version))
            .collect(groupingBy(Wertversion::beginn));
  }

  public Optional<Wertversion> aktuell(Instant beginn) {
    return Optional.ofNullable(jeBeginn.get(beginn)).map(List::getLast);
  }

  public Versionsentscheidung entscheiden(Instant version, List<Viertelstundenwert> werte) {
    var gleich = new ArrayList<Wertversion>();
    var abweichend = new ArrayList<Wertversion>();
    var unzulaessig = new ArrayList<Wertversion>();
    var nachtraeglichUnzulaessig = new ArrayList<Instant>();
    var ohneKorrekturgrund = new ArrayList<Instant>();
    int korrigiert = 0;
    int verspaetet = 0;
    for (var wert : werte) {
      var bisher = jeBeginn.getOrDefault(wert.beginn(), List.of());
      if (bisher.isEmpty()) {
        continue;
      }
      var selbe = bisher.stream().filter(alt -> alt.version().equals(version)).findFirst();
      if (selbe.isPresent() && gleichesErgebnis(selbe.get(), wert)) {
        gleich.add(selbe.get());
        continue;
      }
      if (selbe.isPresent()) {
        abweichend.add(selbe.get());
        continue;
      }
      var vorgaenger =
          bisher.stream().filter(alt -> alt.version().isBefore(version)).reduce((a, b) -> b);
      var nachfolger = bisher.stream().filter(alt -> alt.version().isAfter(version)).findFirst();
      var hierher = new Statuswechsel(vorgaenger.map(Wertversion::status), wert.status());
      if (nachfolger.isEmpty()) {
        korrigiert++;
        if (!hierher.zulaessig()) {
          unzulaessig.add(vorgaenger.orElseThrow());
        } else if (hierher.pflichtangaben().contains(KORREKTURGRUND) && !wert.hat(KORREKTURGRUND)) {
          ohneKorrekturgrund.add(wert.beginn());
        }
      } else {
        verspaetet++;
        var weiter = new Statuswechsel(Optional.of(wert.status()), nachfolger.get().status());
        if (!hierher.zulaessig() || !weiter.zulaessig()) {
          nachtraeglichUnzulaessig.add(wert.beginn());
        }
      }
    }
    if (!abweichend.isEmpty()) {
      return new Versionsentscheidung.Widerspruch(abweichend.getFirst().nachricht());
    }
    if (!gleich.isEmpty()) {
      var erste = gleich.getFirst();
      return gleich.size() == werte.size()
          ? new Versionsentscheidung.Dublette(erste.lieferung(), erste.nachricht())
          : new Versionsentscheidung.Widerspruch(erste.nachricht());
    }
    if (!unzulaessig.isEmpty()) {
      var erste = unzulaessig.getFirst();
      return new Versionsentscheidung.Unzulaessig(erste.nachricht(), erste.beginn());
    }
    if (verspaetet > 0) {
      return new Versionsentscheidung.VerspaeteteVersion(
          nachtraeglichUnzulaessig, ohneKorrekturgrund);
    }
    if (korrigiert > 0) {
      return new Versionsentscheidung.Korrektur(ohneKorrekturgrund);
    }
    return new Versionsentscheidung.Neu();
  }

  private static boolean gleichesErgebnis(Wertversion alt, Viertelstundenwert neu) {
    return alt.status() == neu.status() && alt.wert().compareTo(neu.wert()) == 0;
  }
}
