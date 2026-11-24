package de.dmnsoftware.simulator.messstellenbetreiber;

import de.dmnsoftware.simulator.netzbetreiber.Antwort;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Bestaetigung;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class Messstellenbetreiber {

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final String id;

  private final Map<String, String> messlokationen;

  private final List<Zaehlerstandmeldung> vorgemerkt = new ArrayList<>();

  public Messstellenbetreiber(String id, Map<String, String> messlokationen) {
    this.id = id;
    this.messlokationen = new HashMap<>(messlokationen);
  }

  public String id() {
    return id;
  }

  public synchronized Optional<String> melo(String malo) {
    return Optional.ofNullable(messlokationen.get(malo));
  }

  public synchronized void merken(String malo, String melo) {
    messlokationen.putIfAbsent(malo, melo);
  }

  public synchronized void vormerken(List<Antwort> antworten) {
    for (var antwort : antworten) {
      switch (antwort) {
        case Bestaetigung(var anmeldung, var beginn) ->
            meldung(anmeldung.lieferant(), anmeldung.malo(), beginn).ifPresent(vorgemerkt::add);
        case Beendigung beendigung ->
            meldung(beendigung.altlieferant(), beendigung.malo(), beendigung.zuordnungsende())
                .ifPresent(vorgemerkt::add);
        default -> {}
      }
    }
  }

  public synchronized List<Zaehlerstandmeldung> faellige(Instant jetzt) {
    var faellig =
        vorgemerkt.stream().filter(meldung -> !meldung.ablesung().isAfter(jetzt)).toList();
    vorgemerkt.removeAll(faellig);
    return faellig;
  }

  private Optional<Zaehlerstandmeldung> meldung(String lieferant, String malo, LocalDate tag) {
    var ablesung = tag.atStartOfDay(DEUTSCHE_ZEIT).toInstant();
    return Optional.ofNullable(messlokationen.get(malo))
        .map(melo ->
            new Zaehlerstandmeldung(lieferant, malo, melo, ablesung, stand(melo, ablesung)));
  }

  private static BigDecimal stand(String melo, Instant ablesung) {
    long tage = ablesung.getEpochSecond() / 86_400;
    return BigDecimal.valueOf(Math.floorMod(melo.hashCode(), 50_000) + tage % 10_000);
  }
}
