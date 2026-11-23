package de.dmnsoftware.mako.edifact.api;

import java.util.UUID;

public sealed interface NachrichtZumVersand permits ContrlZumVersand, AntwortdateiZumVersand {

  UUID auftrag();

  String mandant();

  Umschlag umschlag();
}
