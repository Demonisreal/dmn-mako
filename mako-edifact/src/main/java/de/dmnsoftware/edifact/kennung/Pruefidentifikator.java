package de.dmnsoftware.edifact.kennung;

public record Pruefidentifikator(int nummer) {

  public Pruefidentifikator {
    if (nummer < 10_000 || nummer > 99_999) {
      throw new IllegalArgumentException("Prüfidentifikator hat nicht fünf Stellen");
    }
  }

  public static Pruefidentifikator aus(String text) {
    if (text.length() != 5 || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
      throw new IllegalArgumentException("Prüfidentifikator ist keine n5-Zahl");
    }
    return new Pruefidentifikator(Integer.parseInt(text));
  }

  public String alsText() {
    return Integer.toString(nummer);
  }
}
