package de.dmnsoftware.mako.messwerte.internal.domain.version;

import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.ERSATZWERTBILDUNGSVERFAHREN;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.GRUND_DER_ERSATZWERTBILDUNG;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.KORREKTURGRUND;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import java.util.Optional;
import java.util.Set;

public record Statuswechsel(Optional<Messwertstatus> von, Messwertstatus nach) {

  public boolean zulaessig() {
    return von.isEmpty() || nach != Messwertstatus.VORLAEUFIG;
  }

  public Set<String> pflichtangaben() {
    if (!zulaessig()) {
      return Set.of();
    }
    return switch (nach) {
      case ERSATZWERT -> Set.of(GRUND_DER_ERSATZWERTBILDUNG, ERSATZWERTBILDUNGSVERFAHREN);
      case WAHR ->
          von.filter(Messwertstatus.WAHR::equals).isPresent() ? Set.of(KORREKTURGRUND) : Set.of();
      case VORLAEUFIG, LIEFERSCHEIN -> Set.of();
    };
  }
}
