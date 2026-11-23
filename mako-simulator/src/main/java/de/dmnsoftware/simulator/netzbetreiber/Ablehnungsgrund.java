package de.dmnsoftware.simulator.netzbetreiber;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public sealed interface Ablehnungsgrund {

  default String code() {
    return switch (this) {
      case Vorlauffrist _ -> "A07";
      case KeineMarktkommunikation _ -> "A02";
      case AnforderungenNichtErfuellbar _ -> "A05";
      case AndereAnmeldungInBearbeitung _ -> "A06";
      case WiderspruchAltlieferant _ -> "A50";
    };
  }

  default String ebd() {
    return switch (this) {
      case Vorlauffrist _,
          KeineMarktkommunikation _,
          AnforderungenNichtErfuellbar _,
          AndereAnmeldungInBearbeitung _ ->
          "E_0622";
      case WiderspruchAltlieferant _ -> "E_0623";
    };
  }

  record Vorlauffrist() implements Ablehnungsgrund {}

  record KeineMarktkommunikation() implements Ablehnungsgrund {}

  record AnforderungenNichtErfuellbar() implements Ablehnungsgrund {}

  record AndereAnmeldungInBearbeitung(LocalDate lieferbeginn, Optional<Instant> naechsteBearbeitung)
      implements Ablehnungsgrund {}

  record WiderspruchAltlieferant(String altlieferant, String codeDritter)
      implements Ablehnungsgrund {}
}
