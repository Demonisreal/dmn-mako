package de.dmnsoftware.mako.edifact.internal.domain;

import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.transport.api.Kanal;
import java.util.Optional;

public final class Absenderbindung {

  private Absenderbindung() {}

  public static Einlesung pruefen(Einlesung einlesung, Optional<Kanal> kanal) {
    if (kanal.isEmpty()) {
      return einlesung;
    }
    var absender =
        switch (einlesung) {
          case Einlesung.Gelesen gelesen -> Optional.of(gelesen.kopf().absender().id());
          case Einlesung.Unlesbar unlesbar -> absender(unlesbar.unb());
          case Einlesung.Abgebrochen _ -> Optional.<String>empty();
        };
    if (absender.isPresent() && !kanal.get().absender().contains(absender.get())) {
      return new Einlesung.Abgebrochen(Abbruchgrund.ABSENDER_NICHT_IM_KANAL);
    }
    return einlesung;
  }

  private static Optional<String> absender(Unb unb) {
    return switch (unb) {
      case Unb.Gelesen gelesen -> Optional.of(gelesen.kopf().absender().id());
      case Unb.Roh roh -> Optional.of(roh.segment().komponente(1, 0));
      case Unb.Unbrauchbar _ -> Optional.empty();
    };
  }
}
