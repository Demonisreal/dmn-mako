package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record MarktpartnerId(String id, Vergabestelle vergabestelle) {

  private static final Pattern FORMAT = Pattern.compile("[0-9]{13}");

  public MarktpartnerId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException("MP-ID muss 13 Ziffern haben");
    }
    switch (vergabestelle) {
      case BDEW -> {
        if (!id.startsWith("99") || id.charAt(2) == '9') {
          throw new IllegalArgumentException(
              "BDEW-Codenummer muss mit 99 und dann 0 bis 8 beginnen");
        }
      }
      case DVGW -> {
        if (!id.startsWith("98")) {
          throw new IllegalArgumentException("DVGW-Codenummer muss mit 98 beginnen");
        }
      }
      case GS1 -> {}
    }
    if (!vergabestelle.verfahren().passt(id)) {
      throw new IllegalArgumentException("MP-ID hat eine falsche Prüfziffer");
    }
  }

  public static MarktpartnerId mitPruefziffer(String zwoelfZiffern, Vergabestelle vergabestelle) {
    return new MarktpartnerId(
        zwoelfZiffern + vergabestelle.verfahren().pruefziffer(zwoelfZiffern), vergabestelle);
  }
}
