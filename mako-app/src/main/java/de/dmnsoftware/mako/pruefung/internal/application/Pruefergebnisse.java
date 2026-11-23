package de.dmnsoftware.mako.pruefung.internal.application;

import de.dmnsoftware.mako.pruefung.internal.domain.Antwortzeile;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis;

public interface Pruefergebnisse {

  boolean anlegen(Pruefergebnis ergebnis);

  void anlegen(Antwortzeile antwort);
}
