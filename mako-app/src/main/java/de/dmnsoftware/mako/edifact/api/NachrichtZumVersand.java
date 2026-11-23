package de.dmnsoftware.mako.edifact.api;

import java.util.UUID;

public sealed interface NachrichtZumVersand
    permits ContrlZumVersand, AntwortdateiZumVersand, UtilmdZumVersand {

  UUID auftrag();

  String mandant();

  Umschlag umschlag();
}
