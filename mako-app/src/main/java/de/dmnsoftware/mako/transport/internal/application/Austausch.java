package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.Kanal;
import java.util.List;

public interface Austausch {

  List<Abholung> abholen(Kanal kanal, int hoechstens, long hoechstgroesse);

  void erledigt(Kanal kanal, Abholung abholung);

  void abgewiesen(Kanal kanal, Abholung abholung);

  void ablegen(Kanal kanal, String dateiname, byte[] inhalt);
}
