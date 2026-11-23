package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

public record Strukturbefund(
    Strukturfehler fehler,
    int segmentposition,
    String tag,
    int elementposition,
    int komponentenposition) {

  static Strukturbefund imSegment(Strukturfehler fehler, Segmentvorkommen vorkommen) {
    return new Strukturbefund(fehler, vorkommen.position(), vorkommen.segment().tag(), 0, 0);
  }

  static Strukturbefund imElement(
      Strukturfehler fehler, Segmentvorkommen vorkommen, Elementdefinition element) {
    return new Strukturbefund(
        fehler,
        vorkommen.position(),
        vorkommen.segment().tag(),
        element.element() + 2,
        element.komponente() + 1);
  }
}
