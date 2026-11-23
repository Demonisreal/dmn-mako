package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat.Wertquelle;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppendefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class Auswerter {

  private static final DateTimeFormatter ZEITPUNKT =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withResolverStyle(ResolverStyle.STRICT);

  private Auswerter() {}

  public static Wahrheit werte(
      Bedingungsausdruck ausdruck, Function<BedingungsId, Wahrheit> belegung) {
    return switch (ausdruck) {
      case BedingungsId id -> belegung.apply(id);
      case Zeitbaustein _, Paketmerkmal _ ->
          throw new IllegalArgumentException(ausdruck.alsText() + " steht nicht in einem Wächter");
      case Und(var teile) -> alle(teile, belegung).reduce(Wahrheit.WAHR, Wahrheit::und);
      case Folge(var teile) -> alle(teile, belegung).reduce(Wahrheit.WAHR, Wahrheit::und);
      case Oder(var teile) -> alle(teile, belegung).reduce(Wahrheit.FALSCH, Wahrheit::oder);
      case GenauEines(var teile) -> Wahrheit.genauEines(alle(teile, belegung).toList());
    };
  }

  public static Zweigwahl waehle(
      Normalform form,
      Function<BedingungsId, Wahrheit> belegung,
      Function<Anforderung, Wahrheit> pruefung) {
    return waehle(form.zweige(), belegung, pruefung);
  }

  private static Zweigwahl waehle(
      List<Zweig> zweige,
      Function<BedingungsId, Wahrheit> belegung,
      Function<Anforderung, Wahrheit> pruefung) {
    boolean offen = false;
    Zweigwahl verletzung = new Zweigwahl.GreiftNicht();
    for (var zweig : zweige) {
      switch (werte(zweig.waechter(), belegung)) {
        case FALSCH -> {}
        case UNBEKANNT -> offen = true;
        case WAHR -> {
          var gesamt = Wahrheit.WAHR;
          Anforderung erste = null;
          for (var anforderung : zweig.anforderungen()) {
            var teil = pruefe(anforderung, belegung, pruefung);
            if (teil.wahrheit() == Wahrheit.FALSCH && erste == null) {
              erste = teil.verletzt();
            }
            gesamt = gesamt.und(teil.wahrheit());
          }
          switch (gesamt) {
            case WAHR -> {
              return new Zweigwahl.Erfuellt(zweig);
            }
            case UNBEKANNT -> offen = true;
            case FALSCH -> {
              if (verletzung instanceof Zweigwahl.GreiftNicht) {
                verletzung = new Zweigwahl.Verletzt(zweig, erste);
              }
            }
          }
        }
      }
    }
    return offen ? new Zweigwahl.Offen() : verletzung;
  }

  private record Teilergebnis(Wahrheit wahrheit, Anforderung verletzt) {}

  private static Teilergebnis pruefe(
      Anforderung anforderung,
      Function<BedingungsId, Wahrheit> belegung,
      Function<Anforderung, Wahrheit> pruefung) {
    return switch (anforderung) {
      case Anforderung.Bedingung _, Anforderung.Paketzaehlung _ ->
          new Teilergebnis(pruefung.apply(anforderung), anforderung);
      case Anforderung.GenauEine(var alternativen) ->
          new Teilergebnis(
              Wahrheit.genauEines(
                  alternativen.stream()
                      .map(alternative ->
                          alternative.stream()
                              .map(teil -> pruefe(teil, belegung, pruefung).wahrheit())
                              .reduce(Wahrheit.WAHR, Wahrheit::und))
                      .toList()),
              anforderung);
      case Anforderung.Auswahl(var _, var zweige) ->
          switch (waehle(zweige, belegung, pruefung)) {
            case Zweigwahl.GreiftNicht _, Zweigwahl.Erfuellt _ ->
                new Teilergebnis(Wahrheit.WAHR, anforderung);
            case Zweigwahl.Offen _ -> new Teilergebnis(Wahrheit.UNBEKANNT, anforderung);
            case Zweigwahl.Verletzt(var _, var verletzt) ->
                new Teilergebnis(Wahrheit.FALSCH, verletzt);
          };
    };
  }

  public static Wahrheit werte(Praedikat praedikat, Pruefstelle stelle) {
    return switch (praedikat) {
      case Praedikat.Vorhanden(var pfad, var bereich) -> vorhanden(pfad, bereich, stelle);
      case Praedikat.Anzahl(var pfad, var bereich, var operator, int anzahl) ->
          Wahrheit.von(
              operator.gilt(
                  Long.compare(bereiche(bereich, stelle).flatMap(pfad::in).count(), anzahl)));
      case Praedikat.Wert(var quelle, var erlaubt, int position) ->
          beliebiger(
              werte(quelle, stelle),
              wert ->
                  position == 0
                      ? erlaubt.contains(wert)
                      : wert.length() >= position
                          && erlaubt.contains(wert.substring(position - 1, position)));
      case Praedikat.Laenge(var quelle, int zeichen) ->
          beliebiger(werte(quelle, stelle), wert -> wert.length() == zeichen);
      case Praedikat.Vergleich(var links, var operator, var rechts, var art) ->
          vergleich(links, operator, rechts, art, stelle);
      case Praedikat.Referenz(var wert, var menge, var bereich) -> {
        var gesucht = werte(wert, stelle).toList();
        if (gesucht.isEmpty()) {
          yield Wahrheit.UNBEKANNT;
        }
        var vorhanden = bereiche(bereich, stelle).flatMap(menge::werte).toList();
        yield Wahrheit.von(vorhanden.containsAll(gesucht));
      }
      case Praedikat.Format(var regel) -> eigenerWert(stelle, wert -> format(regel, wert));
      case Praedikat.Kennungsformat(var art) ->
          eigenerWert(stelle, wert -> Wahrheit.von(kennung(art, wert)));
      case Praedikat.Zeitzone(boolean sommerzeit, var tabelle) ->
          eigenerWert(
              stelle,
              wert ->
                  zeitpunkt(wert)
                      .map(zeit -> {
                        var gilt = tabelle.sommerzeit(zeit);
                        return sommerzeit ? gilt : gilt.nicht();
                      })
                      .orElse(Wahrheit.UNBEKANNT));
      case Praedikat.GenauEinmalJe(var je) -> genauEinmalJe(je, stelle);
      case Praedikat.JeWertGenauEinmal(var quelle, var ziel) -> {
        var vorgang = stelle.instanz().vorgang(stelle.baum().struktur());
        var zielwerte = ziel.werte(vorgang).toList();
        yield Wahrheit.von(
            quelle
                .werte(vorgang)
                .distinct()
                .allMatch(wert -> zielwerte.stream().filter(wert::equals).count() == 1));
      }
      case Praedikat.Empfangszeitpunkt() ->
          eigenerWert(
              stelle,
              wert ->
                  zeitpunkt(wert)
                      .map(zeit -> Wahrheit.von(!zeit.isAfter(stelle.empfangenUm())))
                      .orElse(Wahrheit.UNBEKANNT));
      case Praedikat.Extern _, Praedikat.NichtPruefbar _ -> Wahrheit.UNBEKANNT;
      case Praedikat.Alle(var teile) ->
          teile.stream().map(teil -> werte(teil, stelle)).reduce(Wahrheit.WAHR, Wahrheit::und);
      case Praedikat.Eines(var teile) ->
          teile.stream().map(teil -> werte(teil, stelle)).reduce(Wahrheit.FALSCH, Wahrheit::oder);
      case Praedikat.Keins(var teile) ->
          teile.stream()
              .map(teil -> werte(teil, stelle))
              .reduce(Wahrheit.FALSCH, Wahrheit::oder)
              .nicht();
    };
  }

  private static Stream<Wahrheit> alle(
      List<Bedingungsausdruck> teile, Function<BedingungsId, Wahrheit> belegung) {
    return teile.stream().map(teil -> werte(teil, belegung));
  }

  private static Wahrheit vorhanden(Segmentpfad pfad, Bereich bereich, Pruefstelle stelle) {
    return switch (bereich.art()) {
      case DASSELBE_SEGMENT ->
          stelle
              .segment()
              .map(vorkommen -> Wahrheit.von(pfad.ziel().passt(vorkommen.segment())))
              .orElse(Wahrheit.UNBEKANNT);
      case UEBERTRAGUNGSDATEI -> Wahrheit.von(pfad.ziel().passt(stelle.unb()));
      case KEINE -> Wahrheit.von(bereiche(bereich, stelle).flatMap(pfad::in).findAny().isEmpty());
      default -> Wahrheit.von(bereiche(bereich, stelle).flatMap(pfad::in).findAny().isPresent());
    };
  }

  private static Stream<Gruppeninstanz> bereiche(Bereich bereich, Pruefstelle stelle) {
    var instanz = stelle.instanz();
    return switch (bereich.art()) {
      case DIESE -> Stream.of(bereich.gruppe().flatMap(instanz::naechste).orElse(instanz));
      case NACHRICHT, UEBERTRAGUNGSDATEI -> Stream.of(instanz.wurzel());
      case VORGANG, IRGENDEINE, KEINE, DASSELBE_SEGMENT ->
          Stream.of(instanz.vorgang(stelle.baum().struktur()));
    };
  }

  private static Stream<String> werte(Wertquelle quelle, Pruefstelle stelle) {
    return switch (quelle) {
      case Wertquelle.EigenerWert() -> stelle.wert().stream();
      case Wertquelle.Pfad(var pfad, var bereich) ->
          bereich.art() == Bereich.Art.UEBERTRAGUNGSDATEI
              ? Stream.empty()
              : bereiche(bereich, stelle).flatMap(pfad::werte);
    };
  }

  private static Wahrheit beliebiger(Stream<String> werte, Predicate<String> bedingung) {
    return Wahrheit.von(werte.anyMatch(bedingung));
  }

  private static Wahrheit eigenerWert(Pruefstelle stelle, Function<String, Wahrheit> pruefung) {
    return stelle.wert().map(pruefung).orElse(Wahrheit.UNBEKANNT);
  }

  private static Wahrheit vergleich(
      Wertquelle links,
      Vergleichsoperator operator,
      Wertquelle rechts,
      Praedikat.Vergleichsart art,
      Pruefstelle stelle) {
    var linkeWerte = werte(links, stelle).toList();
    var rechteWerte = werte(rechts, stelle).toList();
    if (linkeWerte.isEmpty() || rechteWerte.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    var ergebnis = Wahrheit.WAHR;
    for (var linker : linkeWerte) {
      for (var rechter : rechteWerte) {
        ergebnis = ergebnis.und(vergleiche(linker, operator, rechter, art));
      }
    }
    return ergebnis;
  }

  private static Wahrheit vergleiche(
      String links, Vergleichsoperator operator, String rechts, Praedikat.Vergleichsart art) {
    return switch (art) {
      case TEXT -> Wahrheit.von(operator.gilt(links.compareTo(rechts)));
      case ZAHL ->
          zahl(links)
              .flatMap(l -> zahl(rechts).map(r -> Wahrheit.von(operator.gilt(l.compareTo(r)))))
              .orElse(Wahrheit.UNBEKANNT);
      case ZEITPUNKT ->
          zeitpunkt(links)
              .flatMap(l -> zeitpunkt(rechts).map(r -> Wahrheit.von(operator.gilt(l.compareTo(r)))))
              .orElse(Wahrheit.UNBEKANNT);
      case DATUM ->
          links.length() < 8 || rechts.length() < 8
              ? Wahrheit.UNBEKANNT
              : Wahrheit.von(
                  operator.gilt(links.substring(0, 8).compareTo(rechts.substring(0, 8))));
    };
  }

  private static Wahrheit genauEinmalJe(Segmentpfad je, Pruefstelle stelle) {
    var gegenstand = stelle.gegenstand();
    var bezug =
        je.gruppe()
            .flatMap(stelle.instanz()::naechste)
            .filter(
                instanz -> instanz.segmente().stream().anyMatch(v -> je.ziel().passt(v.segment())));
    if (gegenstand.isEmpty() || bezug.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    long anzahl =
        switch (gegenstand.get()) {
          case Gruppendefinition gruppe ->
              bezug
                  .get()
                  .mitNachfahren()
                  .filter(instanz -> instanz.definition().equals(gruppe))
                  .count();
          case Segmentdefinition segment ->
              bezug
                  .get()
                  .alleSegmente()
                  .filter(vorkommen -> vorkommen.definition().equals(segment))
                  .count();
        };
    return Wahrheit.von(anzahl == 1);
  }

  private static Wahrheit format(Formatregel regel, String wert) {
    return switch (regel) {
      case Formatregel.Zahlbereich(var operator, var grenze) ->
          zahl(wert)
              .map(zahl -> Wahrheit.von(operator.gilt(zahl.compareTo(grenze))))
              .orElse(Wahrheit.FALSCH);
      case Formatregel.Nachkommastellen(int hoechstens) ->
          zahl(wert)
              .map(_ -> Wahrheit.von(nachkommastellen(wert) <= hoechstens))
              .orElse(Wahrheit.FALSCH);
      case Formatregel.Endung(var endung) -> Wahrheit.von(wert.endsWith(endung));
      case Formatregel.Ausschnitt(int von, int bis, var gleich) ->
          Wahrheit.von(wert.length() >= bis && wert.substring(von - 1, bis).equals(gleich));
      case Formatregel.Grossbuchstaben() ->
          Wahrheit.von(wert.chars().noneMatch(Character::isLowerCase));
    };
  }

  private static int nachkommastellen(String wert) {
    int komma = Math.max(wert.indexOf('.'), wert.indexOf(','));
    return komma < 0 ? 0 : wert.length() - komma - 1;
  }

  private static boolean kennung(Praedikat.Kennungsart art, String wert) {
    try {
      switch (art) {
        case MARKTLOKATION -> new MaloId(wert);
        case MESSLOKATION -> new MeloId(wert);
      }
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static Optional<BigDecimal> zahl(String wert) {
    if (!wert.matches("-?[0-9]+([.,][0-9]+)?")) {
      return Optional.empty();
    }
    return Optional.of(new BigDecimal(wert.replace(',', '.')));
  }

  private static Optional<Instant> zeitpunkt(String wert) {
    if (wert.length() < 13) {
      return Optional.empty();
    }
    try {
      var lokal = LocalDateTime.parse(wert.substring(0, 12), ZEITPUNKT);
      return Optional.of(lokal.toInstant(ZoneOffset.of(wert.substring(12))));
    } catch (DateTimeException e) {
      return Optional.empty();
    }
  }
}
