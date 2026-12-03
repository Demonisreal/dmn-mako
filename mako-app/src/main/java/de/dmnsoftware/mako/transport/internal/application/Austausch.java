package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.Kanal;
import java.util.List;
import java.util.Optional;

public interface Austausch {

  List<Abholung> anstehend(Kanal kanal, int hoechstens);

  Optional<byte[]> lesen(Kanal kanal, Abholung abholung, long hoechstgroesse);

  void erledigt(Kanal kanal, Abholung abholung);

  void abgewiesen(Kanal kanal, Abholung abholung);

  void ablegen(Kanal kanal, String dateiname, byte[] inhalt);
}
