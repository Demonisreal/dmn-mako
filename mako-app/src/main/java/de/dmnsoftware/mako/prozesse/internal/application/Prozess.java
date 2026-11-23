package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginn;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import java.util.Map;

public sealed interface Prozess {

  Vorgangskopf kopf();

  default String status() {
    return switch (this) {
      case Beginn beginn -> beginn.automat().status().name();
      case Ende ende -> ende.automat().status().name();
    };
  }

  default int schrittnummer() {
    return switch (this) {
      case Beginn beginn -> beginn.automat().schrittnummer();
      case Ende ende -> ende.automat().schrittnummer();
    };
  }

  default Map<Fristart, Friststand> fristen() {
    return switch (this) {
      case Beginn beginn -> beginn.automat().fristen();
      case Ende ende -> ende.automat().fristen();
    };
  }

  record Beginn(Vorgangskopf kopf, Lieferbeginn automat) implements Prozess {}

  record Ende(Vorgangskopf kopf, Lieferende automat) implements Prozess {}
}
