package de.dmnsoftware.mako.prozesse.internal.domain.vorgang;

import java.util.List;

public record Vorgangsschritt<S extends Enum<S>, E>(
    int nummer, E ereignis, S von, Uebergang<S> uebergang) {

  public S nach() {
    return uebergang.nach(von);
  }

  public List<Aktion> aktionen() {
    return uebergang.aktionen();
  }
}
