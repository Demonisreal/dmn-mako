package de.dmnsoftware.mako.pruefung.api;

import de.dmnsoftware.edifact.nachricht.Utilmd;

public interface Ausgangspruefung {

  Ausgangsbefund pruefe(String mandant, Utilmd utilmd);
}
