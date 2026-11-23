package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.NeloId;
import de.dmnsoftware.edifact.kennung.SrId;
import de.dmnsoftware.edifact.kennung.TrId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat.Wertquelle;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppendefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturelement;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class Auswerter {

  private static final DateTimeFormatter DATUM =
      DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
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
      case Praedikat.Vorhanden(var pfad, var bereich, var element) ->
          vorhanden(pfad, bereich, element, stelle);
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
      case Praedikat.Belegt(var quelle) ->
          Wahrheit.von(werte(quelle, stelle).findAny().isPresent());
      case Praedikat.Laenge(var quelle, int zeichen) ->
          beliebiger(werte(quelle, stelle), wert -> wert.length() == zeichen);
      case Praedikat.Vergleich(var links, var operator, var rechts, var art) ->
          vergleich(links, operator, rechts, art, stelle);
      case Praedikat.AlleGleich(var pfad, var bereich) ->
          Wahrheit.von(bereiche(bereich, stelle).flatMap(pfad::werte).distinct().count() <= 1);
      case Praedikat.Zeitabstand zeitabstand -> zeitabstand(zeitabstand, stelle);
      case Praedikat.Tagesabstand(var punkt, var gegen, var bereich, var erlaubt) ->
          tagesabstand(punkt, gegen, bereich, erlaubt, stelle);
      case Praedikat.Referenz(var wert, var menge, var bereich) -> {
        var gesucht = werte(wert, stelle).toList();
        if (gesucht.isEmpty()) {
          yield Wahrheit.UNBEKANNT;
        }
        var vorhanden = bereiche(bereich, stelle).flatMap(menge::werte).toList();
        yield Wahrheit.von(vorhanden.containsAll(gesucht));
      }
      case Praedikat.Format(var regel) -> eigenerWert(stelle, wert -> format(regel, wert));
      case Praedikat.Kennungsformat(var art) -> eigenerWert(stelle, wert -> kennung(art, wert));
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
      case Praedikat.Monatserster(var tabelle) ->
          eigenerWert(
              stelle,
              wert ->
                  zeitpunkt(wert)
                      .map(zeit -> monatserster(zeit, tabelle))
                      .orElse(Wahrheit.UNBEKANNT));
      case Praedikat.AnzahlJe je -> anzahlJe(je, stelle);
      case Praedikat.JeWertGenauEinmal(var quelle) -> jeWertGenauEinmal(quelle, stelle);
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

  private static Wahrheit vorhanden(
      Segmentpfad pfad,
      Bereich bereich,
      Optional<Praedikat.Elementwert> element,
      Pruefstelle stelle) {
    Predicate<Segmentvorkommen> passt =
        vorkommen ->
            element
                .map(gesucht ->
                    vorkommen
                        .definition()
                        .element(gesucht.de(), 1)
                        .map(definition ->
                            vorkommen
                                .segment()
                                .komponente(definition.element(), definition.komponente())
                                .equals(gesucht.wert()))
                        .orElse(false))
                .orElse(true);
    return switch (bereich.art()) {
      case DASSELBE_SEGMENT ->
          stelle
              .segment()
              .map(vorkommen ->
                  Wahrheit.von(pfad.ziel().passt(vorkommen.segment()) && passt.test(vorkommen)))
              .orElse(Wahrheit.UNBEKANNT);
      case UEBERTRAGUNGSDATEI -> Wahrheit.von(pfad.ziel().passt(stelle.unb()));
      case KEINE ->
          Wahrheit.von(
              bereiche(bereich, stelle).flatMap(pfad::in).filter(passt).findAny().isEmpty());
      default ->
          Wahrheit.von(
              bereiche(bereich, stelle).flatMap(pfad::in).filter(passt).findAny().isPresent());
    };
  }

  private static Stream<Gruppeninstanz> bereiche(Bereich bereich, Pruefstelle stelle) {
    var instanz = stelle.instanz();
    return switch (bereich.art()) {
      case DIESE -> Stream.of(bereich.gruppe().flatMap(instanz::naechste).orElse(instanz));
      case VORFAHR_SONST_NACHRICHT ->
          Stream.of(bereich.gruppe().flatMap(instanz::naechste).orElseGet(instanz::wurzel));
      case NACHRICHT, UEBERTRAGUNGSDATEI -> Stream.of(instanz.wurzel());
      case VORGANG, IRGENDEINE, KEINE, DASSELBE_SEGMENT ->
          Stream.of(instanz.vorgang(stelle.baum().struktur()));
    };
  }

  private static Stream<String> werte(Wertquelle quelle, Pruefstelle stelle) {
    return switch (quelle) {
      case Wertquelle.EigenerWert() -> stelle.wert().stream();
      case Wertquelle.ImSegment(var de, int vorkommen) ->
          stelle.segment().stream()
              .flatMap(segment ->
                  segment.definition().element(de, vorkommen).stream()
                      .map(definition ->
                          segment
                              .segment()
                              .komponente(definition.element(), definition.komponente())))
              .filter(wert -> !wert.isEmpty());
      case Wertquelle.Pfad(var pfad, var bereich) ->
          bereich.art() == Bereich.Art.UEBERTRAGUNGSDATEI
              ? umschlagwert(pfad, stelle)
              : bereiche(bereich, stelle).flatMap(pfad::werte);
    };
  }

  private static Stream<String> umschlagwert(Wertpfad pfad, Pruefstelle stelle) {
    if (!pfad.segment().ziel().passt(stelle.unb())) {
      return Stream.empty();
    }
    return stelle.umschlag().stream()
        .flatMap(definition -> definition.element(pfad.de(), pfad.vorkommen()).stream())
        .map(element -> stelle.unb().komponente(element.element(), element.komponente()))
        .filter(wert -> !wert.isEmpty());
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

  private static Wahrheit zeitabstand(Praedikat.Zeitabstand regel, Pruefstelle stelle) {
    var bereich = bereiche(regel.bereich(), stelle).toList();
    var punkte = bereich.stream().flatMap(regel.punkt()::werte).map(Auswerter::zeitpunkt).toList();
    var gegen =
        regel.gegen().stream()
            .flatMap(pfad -> bereich.stream().flatMap(pfad::werte))
            .map(Auswerter::zeitpunkt)
            .toList();
    if (punkte.isEmpty() || gegen.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    var ergebnis = Wahrheit.WAHR;
    for (var punkt : punkte) {
      for (var anderer : gegen) {
        if (punkt.isEmpty() || anderer.isEmpty()) {
          return Wahrheit.UNBEKANNT;
        }
        ergebnis = ergebnis.und(zeitabstand(regel, punkt.get(), anderer.get()));
      }
    }
    return ergebnis;
  }

  private static Wahrheit zeitabstand(Praedikat.Zeitabstand regel, Instant eins, Instant zwei) {
    var frueher = eins.isBefore(zwei) ? eins : zwei;
    var spaeter = eins.isBefore(zwei) ? zwei : eins;
    var vorher = regel.tabelle().sommerzeit(frueher);
    var nachher = regel.tabelle().sommerzeit(spaeter);
    if (vorher == Wahrheit.UNBEKANNT || nachher == Wahrheit.UNBEKANNT) {
      return Wahrheit.UNBEKANNT;
    }
    int grenze = regel.stunden();
    if (vorher == Wahrheit.WAHR && nachher == Wahrheit.FALSCH) {
      grenze = regel.sommerNachWinter();
    } else if (vorher == Wahrheit.FALSCH && nachher == Wahrheit.WAHR) {
      grenze = regel.winterNachSommer();
    }
    var abstand = Duration.between(frueher, spaeter);
    return Wahrheit.von(regel.operator().gilt(abstand.compareTo(Duration.ofHours(grenze))));
  }

  private static Wahrheit tagesabstand(
      Wertpfad punkt, Wertpfad gegen, Bereich bereich, Set<Integer> erlaubt, Pruefstelle stelle) {
    var instanzen = bereiche(bereich, stelle).toList();
    var punkte = instanzen.stream().flatMap(punkt::werte).map(Auswerter::datum).toList();
    var andere = instanzen.stream().flatMap(gegen::werte).map(Auswerter::datum).toList();
    if (punkte.isEmpty() || andere.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    var ergebnis = Wahrheit.WAHR;
    for (var eins : punkte) {
      for (var zwei : andere) {
        if (eins.isEmpty() || zwei.isEmpty()) {
          return Wahrheit.UNBEKANNT;
        }
        long tage = Math.abs(ChronoUnit.DAYS.between(eins.get(), zwei.get()));
        ergebnis = ergebnis.und(Wahrheit.von(erlaubt.contains((int) tage)));
      }
    }
    return ergebnis;
  }

  private static Wahrheit monatserster(Instant zeitpunkt, Zeittabelle tabelle) {
    var sommer = tabelle.sommerzeit(zeitpunkt);
    if (sommer == Wahrheit.UNBEKANNT) {
      return Wahrheit.UNBEKANNT;
    }
    var deutsch =
        zeitpunkt.atOffset(ZoneOffset.ofHours(sommer == Wahrheit.WAHR ? 2 : 1)).toLocalDateTime();
    return Wahrheit.von(
        deutsch.getDayOfMonth() == 1 && deutsch.toLocalTime().equals(LocalTime.MIDNIGHT));
  }

  private static Wahrheit anzahlJe(Praedikat.AnzahlJe regel, Pruefstelle stelle) {
    var gegenstand = stelle.gegenstand();
    var bezug =
        regel.gruppe().isEmpty()
            ? Optional.of(stelle.instanz().wurzel())
            : stelle
                .instanz()
                .naechste(regel.gruppe().get())
                .filter(instanz ->
                    regel
                        .ausloeser()
                        .map(muster -> muster.passt(instanz.ausloeser().segment()))
                        .orElse(true));
    if (gegenstand.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    if (bezug.isPresent()) {
      return Wahrheit.von(passt(regel, vorkommen(gegenstand.get(), bezug.get()), 1));
    }
    var vorgang = stelle.instanz().vorgang(stelle.baum().struktur());
    var bezuege =
        vorgang
            .mitNachfahren()
            .filter(instanz -> regel.gruppe().map(instanz.name()::equals).orElse(false))
            .filter(instanz ->
                regel
                    .ausloeser()
                    .map(muster -> muster.passt(instanz.ausloeser().segment()))
                    .orElse(true))
            .toList();
    if (bezuege.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    var jeBezug = bezuege.stream().map(instanz -> vorkommen(gegenstand.get(), instanz)).toList();
    long anzahl = vorkommen(gegenstand.get(), vorgang);
    if (jeBezug.stream().mapToLong(Long::longValue).sum() == anzahl) {
      return Wahrheit.von(jeBezug.stream().allMatch(gezaehlt -> passt(regel, gezaehlt, 1)));
    }
    return Wahrheit.von(passt(regel, anzahl, bezuege.size()));
  }

  private static boolean passt(Praedikat.AnzahlJe regel, long anzahl, long bezuege) {
    long erwartet = regel.anzahl() * bezuege;
    return regel.hoechstens() ? anzahl <= erwartet : anzahl == erwartet;
  }

  private static Wahrheit jeWertGenauEinmal(Wertpfad quelle, Pruefstelle stelle) {
    var gegenstand = stelle.gegenstand();
    if (gegenstand.isEmpty()) {
      return Wahrheit.UNBEKANNT;
    }
    var vorgang = stelle.instanz().vorgang(stelle.baum().struktur());
    return Wahrheit.von(
        quelle.werte(vorgang).distinct().count() == vorkommen(gegenstand.get(), vorgang));
  }

  private static long vorkommen(Strukturelement gegenstand, Gruppeninstanz bezug) {
    return switch (gegenstand) {
      case Gruppendefinition gruppe ->
          bezug.mitNachfahren().filter(instanz -> instanz.definition().equals(gruppe)).count();
      case Segmentdefinition segment ->
          bezug.alleSegmente().filter(vorkommen -> vorkommen.definition().equals(segment)).count();
    };
  }

  private static Wahrheit format(Formatregel regel, String wert) {
    return switch (regel) {
      case Formatregel.Zahl() -> Wahrheit.von(zahl(wert).isPresent());
      case Formatregel.Zahlbereich(var operator, var grenze) ->
          zahl(wert)
              .map(zahl -> Wahrheit.von(operator.gilt(zahl.compareTo(grenze))))
              .orElse(Wahrheit.FALSCH);
      case Formatregel.Ganzzahl(long mindestens) ->
          Wahrheit.von(
              wert.matches("-?[0-9]+")
                  && new BigDecimal(wert).compareTo(BigDecimal.valueOf(mindestens)) >= 0);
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

  private static Wahrheit kennung(Praedikat.Kennungsart art, String wert) {
    try {
      switch (art) {
        case MARKTLOKATION -> new MaloId(wert);
        case MESSLOKATION -> new MeloId(wert);
        case NETZLOKATION -> new NeloId(wert);
        case TECHNISCHE_RESSOURCE -> new TrId(wert);
        case STEUERBARE_RESSOURCE -> new SrId(wert);
      }
      return Wahrheit.WAHR;
    } catch (IllegalArgumentException e) {
      return Wahrheit.FALSCH;
    }
  }

  private static Optional<BigDecimal> zahl(String wert) {
    if (!wert.matches("-?[0-9]+([.,][0-9]+)?")) {
      return Optional.empty();
    }
    return Optional.of(new BigDecimal(wert.replace(',', '.')));
  }

  private static Optional<LocalDate> datum(String wert) {
    if (wert.length() < 8) {
      return Optional.empty();
    }
    try {
      return Optional.of(LocalDate.parse(wert.substring(0, 8), DATUM));
    } catch (DateTimeException e) {
      return Optional.empty();
    }
  }

  static Optional<Instant> zeitpunkt(String wert) {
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
