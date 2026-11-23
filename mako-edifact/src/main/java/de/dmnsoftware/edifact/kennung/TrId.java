package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record TrId(String id) {

  private static final Pattern FORMAT = Pattern.compile("D[0-9A-Z]{9}[0-9]");

  public TrId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException("TR-ID muss 11 Zeichen haben und mit D beginnen");
    }
    if (!Pruefziffernverfahren.ASCII.passt(id)) {
      throw new IllegalArgumentException("TR-ID hat eine falsche Prüfziffer");
    }
  }

  public static TrId mitPruefziffer(String zehnZeichen) {
    return new TrId(zehnZeichen + Pruefziffernverfahren.ASCII.pruefziffer(zehnZeichen));
  }
}
