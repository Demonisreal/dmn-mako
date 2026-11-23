package de.dmnsoftware.simulator.postfach;

import java.util.List;

public interface Postfach {

  List<Datei> abholen(int hoechstens);

  void ablegen(String dateiname, byte[] inhalt);

  record Datei(String name, byte[] inhalt) {}
}
