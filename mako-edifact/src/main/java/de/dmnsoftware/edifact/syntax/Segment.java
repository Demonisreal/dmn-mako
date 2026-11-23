package de.dmnsoftware.edifact.syntax;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

public record Segment(String tag, List<Datenelement> elemente) {

  private static final Pattern TAG = Pattern.compile("[A-Z][A-Z0-9]{2}");

  public Segment {
    if (!gueltigeKennung(tag)) {
      throw new IllegalArgumentException("Ungültige Segmentkennung");
    }
    if (tag.equals("UNA")) {
      throw new IllegalArgumentException("UNA ist kein Segment, sondern Teil der Trennzeichen");
    }
    elemente = List.copyOf(elemente);
  }

  public Segment(String tag, Datenelement... elemente) {
    this(tag, Arrays.asList(elemente));
  }

  static boolean gueltigeKennung(String tag) {
    return TAG.matcher(tag).matches();
  }

  public Datenelement element(int index) {
    return index < elemente.size() ? elemente.get(index) : Datenelement.LEER;
  }

  public String komponente(int element, int komponente) {
    return element(element).komponente(komponente);
  }

  public String qualifier() {
    return komponente(0, 0);
  }

  public Segment gekuerzt() {
    var gekuerzt = elemente.stream().map(Datenelement::gekuerzt).toList();
    int ende = gekuerzt.size();
    while (ende > 0 && gekuerzt.get(ende - 1).istLeer()) {
      ende--;
    }
    return new Segment(tag, gekuerzt.subList(0, ende));
  }

  public String alsText(Trennzeichen trennzeichen) {
    var text = new StringBuilder(tag);
    for (var element : elemente) {
      text.append(trennzeichen.datenelement());
      for (int i = 0; i < element.komponenten().size(); i++) {
        if (i > 0) {
          text.append(trennzeichen.komponente());
        }
        for (char c : element.komponenten().get(i).toCharArray()) {
          if (trennzeichen.mussFreigegeben(c)) {
            text.append(trennzeichen.freigabe());
          }
          text.append(c);
        }
      }
    }
    return text.append(trennzeichen.segmentende()).toString();
  }
}
