package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface Importposten {

  boolean anlegen(Neuerposten posten);

  List<Posten> beanspruchen(Instant jetzt, int hoechstens);

  boolean faellig(Instant jetzt);

  void abschliessen(Posten posten, Postenausgang ausgang);

  boolean erneutOeffnen(String mandant, UUID nachricht, Instant jetzt);

  int offen();

  int fehlgeschlagen();
}
