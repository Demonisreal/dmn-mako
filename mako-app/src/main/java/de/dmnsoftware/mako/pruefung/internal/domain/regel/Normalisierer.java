package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

public final class Normalisierer {

  private final Bedingungskatalog katalog;

  public Normalisierer(Bedingungskatalog katalog) {
    this.katalog = katalog;
  }

  public Normalform normalisiere(Bedingungsausdruck ausdruck) {
    return ohneHinweise(ausdruck).map(this::form).orElse(Normalform.IMMER);
  }

  public Optional<Bedingungsausdruck> ohneHinweise(Bedingungsausdruck ausdruck) {
    return switch (ausdruck) {
      case BedingungsId id ->
          katalog.wirkung(id) == Wirkung.HINWEIS ? Optional.empty() : Optional.of(id);
      case Zeitbaustein baustein -> Optional.of(baustein);
      case Paketmerkmal merkmal -> Optional.of(merkmal);
      case Und(var teile) -> neuGebaut(teile, Und::new);
      case Oder(var teile) -> neuGebaut(teile, Oder::new);
      case GenauEines(var teile) -> neuGebaut(teile, GenauEines::new);
      case Folge(var teile) -> neuGebaut(teile, Folge::new);
    };
  }

  private Optional<Bedingungsausdruck> neuGebaut(
      List<Bedingungsausdruck> teile, Function<List<Bedingungsausdruck>, Bedingungsausdruck> bau) {
    var uebrig = teile.stream().map(this::ohneHinweise).flatMap(Optional::stream).toList();
    return switch (uebrig.size()) {
      case 0 -> Optional.empty();
      case 1 -> Optional.of(uebrig.getFirst());
      default -> Optional.of(bau.apply(uebrig));
    };
  }

  private Normalform form(Bedingungsausdruck ausdruck) {
    return switch (ausdruck) {
      case BedingungsId id ->
          switch (katalog.wirkung(id)) {
            case VORAUSSETZUNG -> einzig(id, List.of());
            case ANFORDERUNG ->
                einzig(Bedingungsausdruck.IMMER, List.of(new Anforderung.Bedingung(id)));
            case BEDINGTE_ANFORDERUNG ->
                einzig(
                    Bedingungsausdruck.IMMER,
                    List.of(
                        new Anforderung.Auswahl(
                            Verknuepfung.EINZIG,
                            List.of(new Zweig(id, List.of(new Anforderung.Bedingung(id)))))));
            case HINWEIS -> throw new IllegalStateException("Hinweis " + id.alsText());
          };
      case Zeitbaustein baustein -> normalisiere(katalog.zeitbaustein(baustein));
      case Paketmerkmal merkmal ->
          einzig(
              reinerWaechter(katalog.paketvoraussetzung(merkmal), merkmal),
              List.of(new Anforderung.Paketzaehlung(merkmal)));
      case Und(var teile) -> verbunden(teile);
      case Folge(var teile) -> verbunden(teile);
      case Oder(var teile) -> auswahl(teile, Verknuepfung.MINDESTENS_EINER);
      case GenauEines(var teile) -> auswahl(teile, Verknuepfung.GENAU_EINER);
    };
  }

  private Bedingungsausdruck reinerWaechter(
      Bedingungsausdruck voraussetzung, Paketmerkmal merkmal) {
    var form = normalisiere(voraussetzung);
    if (form.art() != Verknuepfung.EINZIG || !form.einziger().anforderungen().isEmpty()) {
      throw new Ausdrucksfehler(
          "Paketvoraussetzung von [" + merkmal.paket() + "P] enthält Anforderungen");
    }
    return form.einziger().waechter();
  }

  private Normalform verbunden(List<Bedingungsausdruck> teile) {
    return teile.stream().map(this::form).reduce(this::verbinde).orElseThrow();
  }

  private Normalform verbinde(Normalform links, Normalform rechts) {
    boolean linksMehrere = links.art() != Verknuepfung.EINZIG;
    boolean rechtsMehrere = rechts.art() != Verknuepfung.EINZIG;
    if (linksMehrere && rechtsMehrere) {
      throw new Ausdrucksfehler(
          "Zwei Auswahlen mit Anforderungen in einer Und-Verknüpfung lassen sich nicht normalisieren");
    }
    if (!linksMehrere && !rechtsMehrere) {
      return einzig(links.einziger(), rechts.einziger());
    }
    var zweige =
        linksMehrere
            ? links.zweige().stream().map(zweig -> kombiniert(zweig, rechts.einziger())).toList()
            : rechts.zweige().stream().map(zweig -> kombiniert(links.einziger(), zweig)).toList();
    return new Normalform(linksMehrere ? links.art() : rechts.art(), zweige);
  }

  private Normalform auswahl(List<Bedingungsausdruck> teile, Verknuepfung art) {
    var formen = teile.stream().map(this::form).toList();
    if (formen.stream().allMatch(Normalisierer::reinBoolesch)) {
      var waechter = formen.stream().map(form -> form.einziger().waechter()).toList();
      return einzig(
          art == Verknuepfung.GENAU_EINER ? new GenauEines(waechter) : new Oder(waechter),
          List.of());
    }
    if (formen.stream().allMatch(Normalisierer::bedingteAuswahl)) {
      return einzig(
          Bedingungsausdruck.IMMER,
          List.of(
              new Anforderung.Auswahl(
                  art,
                  formen.stream()
                      .flatMap(form ->
                          ((Anforderung.Auswahl) form.einziger().anforderungen().getFirst())
                              .zweige().stream())
                      .toList())));
    }
    if (formen.stream().allMatch(Normalisierer::ohneWaechter)) {
      if (art == Verknuepfung.MINDESTENS_EINER) {
        throw new Ausdrucksfehler("∨ zwischen Formatbedingungen ohne Voraussetzung");
      }
      return einzig(
          Bedingungsausdruck.IMMER,
          List.of(
              new Anforderung.GenauEine(
                  formen.stream().map(form -> form.einziger().anforderungen()).toList())));
    }
    if (formen.stream().anyMatch(Normalisierer::ohneWaechter)) {
      throw new Ausdrucksfehler(
          "Operand mit Anforderungen, aber ohne Voraussetzung, neben einem Operanden mit"
              + " Voraussetzung");
    }
    return new Normalform(art, formen.stream().flatMap(form -> form.zweige().stream()).toList());
  }

  private static boolean reinBoolesch(Normalform form) {
    return form.art() == Verknuepfung.EINZIG && form.einziger().anforderungen().isEmpty();
  }

  private static boolean bedingteAuswahl(Normalform form) {
    return ohneWaechter(form)
        && form.einziger().anforderungen().size() == 1
        && form.einziger().anforderungen().getFirst() instanceof Anforderung.Auswahl;
  }

  private static boolean ohneWaechter(Normalform form) {
    return form.art() == Verknuepfung.EINZIG && form.einziger().ohneWaechter();
  }

  private static Normalform einzig(Bedingungsausdruck waechter, List<Anforderung> anforderungen) {
    return new Normalform(Verknuepfung.EINZIG, List.of(new Zweig(waechter, anforderungen)));
  }

  private static Normalform einzig(Zweig links, Zweig rechts) {
    return new Normalform(Verknuepfung.EINZIG, List.of(kombiniert(links, rechts)));
  }

  private static Zweig kombiniert(Zweig links, Zweig rechts) {
    List<Anforderung> anforderungen = new ArrayList<>(links.anforderungen());
    anforderungen.addAll(rechts.anforderungen());
    return new Zweig(und(links.waechter(), rechts.waechter()), anforderungen);
  }

  private static Bedingungsausdruck und(Bedingungsausdruck links, Bedingungsausdruck rechts) {
    if (links.equals(Bedingungsausdruck.IMMER)) {
      return rechts;
    }
    if (rechts.equals(Bedingungsausdruck.IMMER)) {
      return links;
    }
    return new Und(Stream.of(links, rechts).flatMap(Normalisierer::konjunkte).toList());
  }

  private static Stream<Bedingungsausdruck> konjunkte(Bedingungsausdruck ausdruck) {
    return ausdruck instanceof Und(var teile) ? teile.stream() : Stream.of(ausdruck);
  }
}
