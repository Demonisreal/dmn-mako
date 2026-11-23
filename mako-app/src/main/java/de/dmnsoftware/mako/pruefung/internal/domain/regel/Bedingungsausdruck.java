package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.List;
import java.util.stream.Collectors;

public sealed interface Bedingungsausdruck permits Bezug, Und, Oder, GenauEines, Folge {

  Bedingungsausdruck IMMER = new Und(List.of());

  default String alsText() {
    return switch (this) {
      case BedingungsId(int nummer) -> "[" + nummer + "]";
      case Zeitbaustein(int nummer) -> "[UB" + nummer + "]";
      case Paketmerkmal merkmal ->
          "["
              + merkmal.paket()
              + "P"
              + merkmal.mindestens()
              + ".."
              + (merkmal.unbegrenzt() ? "n" : merkmal.hoechstens())
              + "]";
      case Und(var teile) -> verbunden(teile, " ∧ ");
      case Oder(var teile) -> verbunden(teile, " ∨ ");
      case GenauEines(var teile) -> verbunden(teile, " ⊻ ");
      case Folge(var teile) ->
          teile.stream()
              .map(teil -> teil instanceof Bezug ? teil.alsText() : "(" + teil.alsText() + ")")
              .collect(Collectors.joining(" "));
    };
  }

  private static String verbunden(List<Bedingungsausdruck> teile, String operator) {
    return teile.stream()
        .map(teil ->
            teil instanceof Bezug || teil instanceof Folge
                ? teil.alsText()
                : "(" + teil.alsText() + ")")
        .collect(Collectors.joining(operator));
  }
}
