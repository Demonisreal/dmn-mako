package de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Fristablauf;
import java.time.Instant;
import java.time.LocalDate;

public sealed interface Lieferbeginnereignis {

  default Lieferbeginnereignisart art() {
    return switch (this) {
      case Versendet _ -> Lieferbeginnereignisart.VERSENDET;
      case Anerkannt _ -> Lieferbeginnereignisart.ANERKANNT;
      case Abgewiesen _ -> Lieferbeginnereignisart.ABGEWIESEN;
      case ExistierendeZuordnung _ -> Lieferbeginnereignisart.EXISTIERENDE_ZUORDNUNG;
      case Bestaetigt _ -> Lieferbeginnereignisart.BESTAETIGT;
      case Abgelehnt _ -> Lieferbeginnereignisart.ABGELEHNT;
      case VersandfristAbgelaufen _ -> Lieferbeginnereignisart.FRIST_VERSAND;
      case AperakfristAbgelaufen _ -> Lieferbeginnereignisart.FRIST_APERAK;
      case AntwortfristAbgelaufen _ -> Lieferbeginnereignisart.FRIST_ANTWORT_NB;
    };
  }

  record Versendet(Instant uebertragungszeitpunkt) implements Lieferbeginnereignis {}

  record Anerkannt() implements Lieferbeginnereignis {}

  record Abgewiesen() implements Lieferbeginnereignis {}

  record ExistierendeZuordnung() implements Lieferbeginnereignis {}

  record Bestaetigt(LocalDate zuordnungsbeginn) implements Lieferbeginnereignis {}

  record Abgelehnt() implements Lieferbeginnereignis {}

  record VersandfristAbgelaufen() implements Lieferbeginnereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.VERSAND;
    }
  }

  record AperakfristAbgelaufen() implements Lieferbeginnereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.APERAK;
    }
  }

  record AntwortfristAbgelaufen() implements Lieferbeginnereignis, Fristablauf {

    @Override
    public Fristart frist() {
      return Fristart.ANTWORT_NB;
    }
  }
}
