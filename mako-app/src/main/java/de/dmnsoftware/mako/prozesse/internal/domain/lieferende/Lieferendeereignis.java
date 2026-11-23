package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Fristablauf;
import java.time.Instant;
import java.time.LocalDate;

public sealed interface Lieferendeereignis {

  default Lieferendeereignisart art() {
    return switch (this) {
      case AntwortVersendet _ -> Lieferendeereignisart.ANTWORT_VERSENDET;
      case Anerkannt _ -> Lieferendeereignisart.ANERKANNT;
      case AntwortAbgewiesen _ -> Lieferendeereignisart.ANTWORT_ABGEWIESEN;
      case BeendigungEingegangen _ -> Lieferendeereignisart.BEENDIGUNG_EINGEGANGEN;
      case SchlusswertEingegangen _ -> Lieferendeereignisart.SCHLUSSWERT_EINGEGANGEN;
      case AntwortfristAbgelaufen _ -> Lieferendeereignisart.FRIST_ANTWORT_LFA;
      case AperakfristAbgelaufen _ -> Lieferendeereignisart.FRIST_APERAK;
      case BeendigungsfristAbgelaufen _ -> Lieferendeereignisart.FRIST_BEENDIGUNG;
      case SchlusswertfristAbgelaufen _ -> Lieferendeereignisart.FRIST_SCHLUSSWERT;
    };
  }

  record AntwortVersendet(Instant uebertragungszeitpunkt) implements Lieferendeereignis {}

  record Anerkannt() implements Lieferendeereignis {}

  record AntwortAbgewiesen() implements Lieferendeereignis {}

  record BeendigungEingegangen(LocalDate zuordnungsende) implements Lieferendeereignis {}

  record SchlusswertEingegangen() implements Lieferendeereignis {}

  record AntwortfristAbgelaufen() implements Lieferendeereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.ANTWORT_LFA;
    }
  }

  record AperakfristAbgelaufen() implements Lieferendeereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.APERAK;
    }
  }

  record BeendigungsfristAbgelaufen() implements Lieferendeereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.BEENDIGUNG;
    }
  }

  record SchlusswertfristAbgelaufen() implements Lieferendeereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.SCHLUSSWERT;
    }
  }
}
