package de.dmnsoftware.mako.edifact.internal.domain;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Unb;
import java.util.List;
import java.util.Optional;

public sealed interface Einlesung {

  record Gelesen(
      Interchangekopf kopf, Segment unb, byte[] kopfdaten, List<Nachrichtenausschnitt> nachrichten)
      implements Einlesung {

    public Gelesen {
      nachrichten = List.copyOf(nachrichten);
    }

    public Unb.Gelesen alsUnb() {
      return new Unb.Gelesen(kopf, unb);
    }
  }

  record Unlesbar(Unb unb, Syntaxbefund befund, Optional<String> nachrichtentyp)
      implements Einlesung {}

  record Abgebrochen(Abbruchgrund grund) implements Einlesung {}
}
