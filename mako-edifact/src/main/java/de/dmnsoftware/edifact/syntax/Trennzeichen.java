package de.dmnsoftware.edifact.syntax;

import java.util.HashSet;
import java.util.Set;

public record Trennzeichen(
    char komponente,
    char datenelement,
    char dezimal,
    char freigabe,
    char reserviert,
    char segmentende,
    boolean unaVorhanden) {

  public static final Trennzeichen STANDARD =
      new Trennzeichen(':', '+', '.', '?', ' ', '\'', false);

  public Trennzeichen {
    var zeichen = new char[] {komponente, datenelement, dezimal, freigabe, reserviert, segmentende};
    Set<Character> verschieden = new HashSet<>();
    for (int i = 0; i < zeichen.length; i++) {
      char c = zeichen[i];
      if (!verschieden.add(c)) {
        throw new IllegalArgumentException("UNA%d ist doppelt vergeben".formatted(i + 1));
      }
      if (Character.isLetterOrDigit(c) || istSteuerzeichen(c) || c > 0xFF) {
        throw new IllegalArgumentException("UNA%d taugt nicht als Trennzeichen".formatted(i + 1));
      }
      if (c == ' ' && i != 4) {
        throw new IllegalArgumentException("Leerzeichen ist nur als reserviertes Zeichen erlaubt");
      }
    }
    if (dezimal != '.' && dezimal != ',') {
      throw new IllegalArgumentException("Dezimalzeichen muss '.' oder ',' sein");
    }
    if (!unaVorhanden
        && (komponente != ':'
            || datenelement != '+'
            || dezimal != '.'
            || freigabe != '?'
            || reserviert != ' '
            || segmentende != '\'')) {
      throw new IllegalArgumentException("Abweichende Trennzeichen brauchen ein UNA-Segment");
    }
  }

  public static Trennzeichen ausUna(String sechsZeichen) {
    if (sechsZeichen.length() != 6) {
      throw new IllegalArgumentException("UNA braucht genau sechs Zeichen");
    }
    return new Trennzeichen(
        sechsZeichen.charAt(0),
        sechsZeichen.charAt(1),
        sechsZeichen.charAt(2),
        sechsZeichen.charAt(3),
        sechsZeichen.charAt(4),
        sechsZeichen.charAt(5),
        true);
  }

  public Trennzeichen mitUna() {
    return new Trennzeichen(
        komponente, datenelement, dezimal, freigabe, reserviert, segmentende, true);
  }

  public String alsUna() {
    return "UNA" + komponente + datenelement + dezimal + freigabe + reserviert + segmentende;
  }

  boolean mussFreigegeben(char c) {
    return c == komponente || c == datenelement || c == freigabe || c == segmentende;
  }

  static boolean istSteuerzeichen(char c) {
    return c < 0x20 || (c >= 0x7F && c <= 0x9F);
  }
}
