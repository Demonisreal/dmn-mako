package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record SrId(String id) {

  private static final Pattern FORMAT = Pattern.compile("C[0-9A-Z]{9}[0-9]");

  public SrId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException("SR-ID muss 11 Zeichen haben und mit C beginnen");
    }
    if (!Pruefziffernverfahren.ASCII.passt(id)) {
      throw new IllegalArgumentException("SR-ID hat eine falsche Prüfziffer");
    }
  }

  public static SrId mitPruefziffer(String zehnZeichen) {
    return new SrId(zehnZeichen + Pruefziffernverfahren.ASCII.pruefziffer(zehnZeichen));
  }
}
