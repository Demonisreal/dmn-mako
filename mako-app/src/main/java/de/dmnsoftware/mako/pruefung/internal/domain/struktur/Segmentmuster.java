package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.syntax.Segment;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public record Segmentmuster(String tag, List<List<Set<String>>> elemente) {

  private static final Pattern TAG = Pattern.compile("[A-Z][A-Z0-9]{2}");

  public Segmentmuster {
    if (!TAG.matcher(tag).matches()) {
      throw new IllegalArgumentException("Segmentmuster ohne gültige Kennung: " + tag);
    }
    elemente =
        elemente.stream()
            .map(komponenten -> komponenten.stream().map(Set::copyOf).toList())
            .toList();
  }

  public static Segmentmuster aus(String text) {
    var teile = text.split("\\+", -1);
    var elemente =
        Arrays.stream(teile)
            .skip(1)
            .map(element ->
                Arrays.stream(element.split(":", -1))
                    .map(komponente ->
                        komponente.isEmpty() || komponente.equals("xxx")
                            ? Set.<String>of()
                            : Set.of(komponente.split("/")))
                    .toList())
            .toList();
    return new Segmentmuster(teile[0], elemente);
  }

  public boolean passt(Segment segment) {
    if (!segment.tag().equals(tag)) {
      return false;
    }
    for (int e = 0; e < elemente.size(); e++) {
      var komponenten = elemente.get(e);
      for (int k = 0; k < komponenten.size(); k++) {
        var erlaubt = komponenten.get(k);
        if (!erlaubt.isEmpty() && !erlaubt.contains(segment.komponente(e, k))) {
          return false;
        }
      }
    }
    return true;
  }
}
