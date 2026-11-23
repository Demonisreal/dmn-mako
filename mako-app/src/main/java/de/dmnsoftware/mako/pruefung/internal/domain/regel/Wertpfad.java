package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public record Wertpfad(Segmentpfad segment, String de, int vorkommen) {

  private static final Pattern DATENELEMENT = Pattern.compile("([0-9]{4})(#([1-9]))?");

  public Wertpfad {
    if (!de.matches("[0-9]{4}") || vorkommen < 1) {
      throw new IllegalArgumentException("Wertpfad ohne gültiges Datenelement: " + de);
    }
  }

  public static Wertpfad aus(String text) {
    var schritte = Segmentpfad.schritte(text);
    var teile = DATENELEMENT.matcher(schritte.getLast());
    if (schritte.size() < 2 || !teile.matches()) {
      throw new IllegalArgumentException("Wertpfad endet nicht mit einem Datenelement: " + text);
    }
    return new Wertpfad(
        Segmentpfad.aus(String.join("/", schritte.subList(0, schritte.size() - 1))),
        teile.group(1),
        teile.group(3) == null ? 1 : Integer.parseInt(teile.group(3)));
  }

  public Stream<String> werte(Gruppeninstanz bereich) {
    return segment
        .in(bereich)
        .flatMap(vorkommen ->
            vorkommen.definition().element(de, this.vorkommen).stream()
                .map(element ->
                    vorkommen.segment().komponente(element.element(), element.komponente())))
        .filter(wert -> !wert.isEmpty());
  }
}
