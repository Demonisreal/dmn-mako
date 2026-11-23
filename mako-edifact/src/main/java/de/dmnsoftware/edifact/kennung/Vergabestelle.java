package de.dmnsoftware.edifact.kennung;

import java.util.Arrays;

public enum Vergabestelle {
  GS1("14", "9", Pruefziffernverfahren.GS1),
  BDEW("500", "293", Pruefziffernverfahren.LOK_WAGGON),
  DVGW("502", "332", Pruefziffernverfahren.LOK_WAGGON);

  private final String unbCode;
  private final String nadCode;
  private final Pruefziffernverfahren verfahren;

  Vergabestelle(String unbCode, String nadCode, Pruefziffernverfahren verfahren) {
    this.unbCode = unbCode;
    this.nadCode = nadCode;
    this.verfahren = verfahren;
  }

  public String unbCode() {
    return unbCode;
  }

  public String nadCode() {
    return nadCode;
  }

  public Pruefziffernverfahren verfahren() {
    return verfahren;
  }

  public static Vergabestelle ausUnbCode(String code) {
    return Arrays.stream(values())
        .filter(stelle -> stelle.unbCode.equals(code))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unbekannter UNB-Qualifier"));
  }

  public static Vergabestelle ausNadCode(String code) {
    return Arrays.stream(values())
        .filter(stelle -> stelle.nadCode.equals(code))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unbekannter NAD-Code"));
  }
}
