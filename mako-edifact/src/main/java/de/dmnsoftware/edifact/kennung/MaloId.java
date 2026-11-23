package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record MaloId(String id) implements Meldepunkt {

  private static final Pattern FORMAT = Pattern.compile("[1-9][0-9]{10}");

  public MaloId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException(
          "MaLo-ID muss 11 Ziffern haben und darf nicht mit 0 beginnen");
    }
    if (!Pruefziffernverfahren.LOK_WAGGON.passt(id)) {
      throw new IllegalArgumentException("MaLo-ID hat eine falsche Prüfziffer");
    }
  }

  public static MaloId mitPruefziffer(String zehnZiffern) {
    return new MaloId(zehnZiffern + Pruefziffernverfahren.LOK_WAGGON.pruefziffer(zehnZiffern));
  }
}
