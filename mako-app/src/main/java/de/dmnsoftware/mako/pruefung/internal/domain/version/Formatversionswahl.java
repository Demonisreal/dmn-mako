package de.dmnsoftware.mako.pruefung.internal.domain.version;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

public final class Formatversionswahl {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  private final Regelwerk regelwerk;

  public Formatversionswahl(Regelwerk regelwerk) {
    this.regelwerk = regelwerk;
  }

  public Optional<Formatversion> waehle(Nachrichtenkennung kennung, Instant bezug) {
    return gueltig(bezug).filter(version -> version.kennt(kennung));
  }

  public Optional<Formatversion> gueltig(Instant bezug) {
    var tag = LocalDate.ofInstant(bezug, BERLIN);
    return regelwerk.versionen().reversed().stream()
        .filter(version -> !version.gueltigAb().isAfter(tag))
        .findFirst();
  }
}
