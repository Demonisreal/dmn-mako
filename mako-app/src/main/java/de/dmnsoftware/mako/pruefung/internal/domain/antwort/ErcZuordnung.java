package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import java.util.Map;

public record ErcZuordnung(Map<Verstossart, Fehlercode> codes) {

  public record Fehlercode(String erc, boolean mitOrt) {}

  public ErcZuordnung {
    codes = Map.copyOf(codes);
  }

  public Fehlercode fuer(Verstossart art) {
    var code = codes.get(art);
    if (code == null) {
      throw new IllegalStateException("Kein ERC für " + art);
    }
    return code;
  }
}
