package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

public sealed interface Vorfallergebnis {

  Geschaeftsvorfall vorfall();

  record Geprueft(Geschaeftsvorfall vorfall, Pruefbefund befund) implements Vorfallergebnis {}

  record NichtVerarbeitet(Geschaeftsvorfall vorfall) implements Vorfallergebnis {}

  record OhneSchablone(Geschaeftsvorfall vorfall) implements Vorfallergebnis {}
}
