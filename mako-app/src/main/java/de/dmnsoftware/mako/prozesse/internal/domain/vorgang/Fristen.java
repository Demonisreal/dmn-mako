package de.dmnsoftware.mako.prozesse.internal.domain.vorgang;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.ABGELAUFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.AUFGEHOBEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.ERLEDIGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.NICHT_BERECHENBAR;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand.OFFEN;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristAufheben;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristErledigen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class Fristen {

  private final EnumMap<Fristart, Friststand> stand = new EnumMap<>(Fristart.class);

  public Fristen(Map<Fristart, Friststand> stand) {
    this.stand.putAll(stand);
  }

  public Map<Fristart, Friststand> stand() {
    return Collections.unmodifiableMap(new EnumMap<>(stand));
  }

  public boolean gesetzt(Fristart art) {
    return stand.containsKey(art);
  }

  public boolean offen(Fristart art) {
    var aktuell = stand.get(art);
    return aktuell == OFFEN || aktuell == NICHT_BERECHENBAR;
  }

  public boolean abgelaufen(Fristart art) {
    return stand.get(art) == ABGELAUFEN;
  }

  public List<Aktion> erledigen(Set<Fristart> arten) {
    return offene().filter(arten::contains).<Aktion>map(FristErledigen::new).toList();
  }

  public List<Aktion> aufheben(Set<Fristart> arten) {
    return offene().filter(arten::contains).<Aktion>map(FristAufheben::new).toList();
  }

  public List<Aktion> abschliessen(Set<Fristart> erledigt) {
    return offene()
        .<Aktion>map(
            art -> erledigt.contains(art) ? new FristErledigen(art) : new FristAufheben(art))
        .toList();
  }

  public boolean ablaufen(Fristart art) {
    if (!offen(art)) {
      return false;
    }
    stand.put(art, ABGELAUFEN);
    return true;
  }

  public void uebernehmen(List<Aktion> aktionen) {
    for (var aktion : aktionen) {
      switch (aktion) {
        case FristSetzen(var art, Faellig _) -> stand.put(art, OFFEN);
        case FristSetzen(var art, KalenderLuecke _) -> stand.put(art, NICHT_BERECHENBAR);
        case FristErledigen(var art) -> stand.put(art, ERLEDIGT);
        case FristAufheben(var art) -> stand.put(art, AUFGEHOBEN);
        default -> {}
      }
    }
  }

  private Stream<Fristart> offene() {
    return stand.keySet().stream().filter(this::offen);
  }
}
