package de.dmnsoftware.edifact.kennung;

public enum Pruefziffernverfahren {
  LOK_WAGGON,
  GS1;

  public int pruefziffer(String ziffern) {
    int summe = 0;
    for (int i = 0; i < ziffern.length(); i++) {
      int ziffer = ziffern.charAt(i) - '0';
      summe +=
          switch (this) {
            case LOK_WAGGON -> i % 2 == 0 ? ziffer : 2 * ziffer;
            case GS1 -> (ziffern.length() - i) % 2 == 1 ? 3 * ziffer : ziffer;
          };
    }
    return (10 - summe % 10) % 10;
  }

  boolean passt(String nummer) {
    int letzte = nummer.length() - 1;
    return nummer.charAt(letzte) - '0' == pruefziffer(nummer.substring(0, letzte));
  }
}
