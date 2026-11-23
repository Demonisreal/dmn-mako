package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.AndereAnmeldungInBearbeitung;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.AnforderungenNichtErfuellbar;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.KeineMarktkommunikation;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.Vorlauffrist;
import java.util.Optional;

final class Anmeldepruefung {

  private final Stichzeiten stichzeiten;

  Anmeldepruefung(Stichzeiten stichzeiten) {
    this.stichzeiten = stichzeiten;
  }

  Optional<Ablehnungsgrund> pruefe(
      Anmeldung anmeldung,
      Marktlokation marktlokation,
      boolean zuordnungsermaechtigt,
      Optional<Anmeldung> laufende) {
    var uebertragungstag = stichzeiten.uebertragungstag(anmeldung.uebertragungszeitpunkt());
    if (stichzeiten
        .spaetesterUebertragungstag(anmeldung.zuordnungsbeginn())
        .filter(uebertragungstag::isAfter)
        .isPresent()) {
      return Optional.of(new Vorlauffrist());
    }
    if (!marktlokation.inMarktkommunikation()) {
      return Optional.of(new KeineMarktkommunikation());
    }
    if (!zuordnungsermaechtigt) {
      return Optional.of(new AnforderungenNichtErfuellbar());
    }
    return laufende.map(this::inBearbeitung);
  }

  AndereAnmeldungInBearbeitung inBearbeitung(Anmeldung laufende) {
    return new AndereAnmeldungInBearbeitung(
        laufende.zuordnungsbeginn(),
        stichzeiten.antwortNetzbetreiber(
            stichzeiten.uebertragungstag(laufende.uebertragungszeitpunkt())));
  }
}
