package de.dmnsoftware.edifact.kennung;

public enum Pruefziffernverfahren {
  LOK_WAGGON,
  GS1,
  ASCII;

  public int pruefziffer(String stellen) {
    int summe = 0;
    for (int i = 0; i < stellen.length(); i++) {
      char zeichen = stellen.charAt(i);
      int wert = zeichen >= '0' && zeichen <= '9' ? zeichen - '0' : zeichen;
      summe +=
          switch (this) {
            case LOK_WAGGON, ASCII -> i % 2 == 0 ? wert : 2 * wert;
            case GS1 -> (stellen.length() - i) % 2 == 1 ? 3 * wert : wert;
          };
    }
    return (10 - summe % 10) % 10;
  }

  boolean passt(String nummer) {
    int letzte = nummer.length() - 1;
    return nummer.charAt(letzte) - '0' == pruefziffer(nummer.substring(0, letzte));
  }
}
