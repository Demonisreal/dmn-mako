package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record NeloId(String id) {

  private static final Pattern FORMAT = Pattern.compile("E[0-9A-Z]{9}[0-9]");

  public NeloId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException("NeLo-ID muss 11 Zeichen haben und mit E beginnen");
    }
    if (!Pruefziffernverfahren.ASCII.passt(id)) {
      throw new IllegalArgumentException("NeLo-ID hat eine falsche Prüfziffer");
    }
  }

  public static NeloId mitPruefziffer(String zehnZeichen) {
    return new NeloId(zehnZeichen + Pruefziffernverfahren.ASCII.pruefziffer(zehnZeichen));
  }
}
