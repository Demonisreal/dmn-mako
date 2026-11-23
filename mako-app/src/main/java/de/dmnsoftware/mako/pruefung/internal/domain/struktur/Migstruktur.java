package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.List;
import java.util.Optional;

public record Migstruktur(String typ, Optional<String> vorgang, List<Strukturelement> inhalt) {

  public Migstruktur {
    inhalt = List.copyOf(inhalt);
  }

  public Gruppendefinition wurzel() {
    return new Gruppendefinition(typ, Migstatus.M, 1, inhalt);
  }
}
