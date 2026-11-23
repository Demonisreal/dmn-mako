package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.Optional;
import java.util.regex.Pattern;

public record Elementformat(Zeichenart art, int mindestens, int hoechstens) {

  private static final Pattern SCHREIBWEISE = Pattern.compile("(an|a|n)(\\.\\.)?([1-9][0-9]{0,3})");
  private static final Pattern ZAHL = Pattern.compile("-?[0-9]+([.,][0-9]+)?");

  public enum Zeichenart {
    ALPHA,
    NUMERISCH,
    ALPHANUMERISCH
  }

  public Elementformat {
    if (mindestens < 1 || hoechstens < mindestens) {
      throw new IllegalArgumentException("Elementformat mit unsinniger Länge");
    }
  }

  public static Elementformat aus(String schreibweise) {
    var teile = SCHREIBWEISE.matcher(schreibweise);
    if (!teile.matches()) {
      throw new IllegalArgumentException(
          "Elementformat " + schreibweise + " ist nicht a, n oder an");
    }
    var art =
        switch (teile.group(1)) {
          case "a" -> Zeichenart.ALPHA;
          case "n" -> Zeichenart.NUMERISCH;
          default -> Zeichenart.ALPHANUMERISCH;
        };
    int laenge = Integer.parseInt(teile.group(3));
    return new Elementformat(art, teile.group(2) == null ? laenge : 1, laenge);
  }

  public Optional<Strukturfehler> pruefe(String wert) {
    int laenge = wert.length();
    switch (art) {
      case NUMERISCH -> {
        if (!ZAHL.matcher(wert).matches()) {
          return Optional.of(Strukturfehler.ZEICHENART_FALSCH);
        }
        laenge = (int) wert.chars().filter(Character::isDigit).count();
      }
      case ALPHA -> {
        if (wert.chars().anyMatch(Character::isDigit)) {
          return Optional.of(Strukturfehler.ZEICHENART_FALSCH);
        }
      }
      case ALPHANUMERISCH -> {}
    }
    if (laenge > hoechstens) {
      return Optional.of(Strukturfehler.ZU_LANG);
    }
    return laenge < mindestens ? Optional.of(Strukturfehler.ZU_KURZ) : Optional.empty();
  }
}
