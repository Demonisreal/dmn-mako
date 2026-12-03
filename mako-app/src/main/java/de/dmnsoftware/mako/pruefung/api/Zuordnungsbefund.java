package de.dmnsoftware.mako.pruefung.api;

import java.util.Optional;

public sealed interface Zuordnungsbefund {

  record Zugeordnet() implements Zuordnungsbefund {}

  record NichtZugeordnet(String erc, Optional<Klaerungsgrund> klaerung)
      implements Zuordnungsbefund {

    public NichtZugeordnet(String erc) {
      this(erc, Optional.empty());
    }
  }

  record NichtGeprueft(String grund) implements Zuordnungsbefund {}
}
