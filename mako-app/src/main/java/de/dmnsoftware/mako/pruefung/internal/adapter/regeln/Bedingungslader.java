package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.AusdruckParser;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdrucksfehler;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungsausdruck;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bereich;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Folge;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Formatregel;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.GenauEines;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Oder;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat.Wertquelle;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Pruefbarkeit;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Segmentpfad;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Und;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Vergleichsoperator;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossangabe;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wertpfad;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wirkung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeitbaustein;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeittabelle;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentmuster;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

final class Bedingungslader {

  private static final Pattern NUMMER = Pattern.compile("[1-9][0-9]{0,4}");
  private static final Pattern ZEITBAUSTEIN = Pattern.compile("UB([1-9])");
  private static final Pattern PAKET = Pattern.compile("([1-9][0-9]{0,2})P");
  private static final Pattern DATENELEMENT = Pattern.compile("[0-9]{4}(#[1-9])?");
  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
  private static final Instant TABELLE_AB = Instant.parse("1996-01-01T00:00:00Z");

  private final Zeittabelle zeittabelle;

  Bedingungslader(Zeittabelle zeittabelle) {
    this.zeittabelle = zeittabelle;
  }

  void lade(
      Yamlknoten abschnitt,
      Map<BedingungsId, Bedingung> bedingungen,
      Map<Integer, Bedingungsausdruck> zeitbausteine) {
    for (var eintrag : abschnitt.eintraege()) {
      var schluessel = eintrag.getKey();
      var knoten = eintrag.getValue();
      var baustein = ZEITBAUSTEIN.matcher(schluessel);
      if (baustein.matches()) {
        zeitbausteine.put(Integer.parseInt(baustein.group(1)), zeitbaustein(knoten));
        continue;
      }
      if (!NUMMER.matcher(schluessel).matches()) {
        throw knoten.fehler("Schlüssel ist keine Bedingungsnummer");
      }
      var id = new BedingungsId(Integer.parseInt(schluessel));
      var bedingung = bedingung(id, knoten);
      var vorher = bedingungen.put(id, bedingung);
      if (vorher != null
          && (vorher.wirkung() != bedingung.wirkung()
              || !vorher.praedikat().equals(bedingung.praedikat())
              || !vorher.waechter().equals(bedingung.waechter()))) {
        throw knoten.fehler("Bedingung " + id.alsText() + " widerspricht der gemeinsamen Fassung");
      }
    }
  }

  static Map<Integer, Bedingungsausdruck> pakete(Yamlknoten abschnitt) {
    Map<Integer, Bedingungsausdruck> pakete = new HashMap<>();
    for (var eintrag : abschnitt.eintraege()) {
      var nummer = PAKET.matcher(eintrag.getKey());
      if (!nummer.matches()) {
        throw eintrag.getValue().fehler("Schlüssel ist kein Paket kP");
      }
      var voraussetzung =
          eintrag.getValue().hat("voraussetzung")
              ? ausdruck(eintrag.getValue().kind("voraussetzung"))
              : Bedingungsausdruck.IMMER;
      pakete.put(Integer.parseInt(nummer.group(1)), voraussetzung);
    }
    return pakete;
  }

  static Bedingungsausdruck ausdruck(Yamlknoten knoten) {
    try {
      return AusdruckParser.lies(knoten.text());
    } catch (Ausdrucksfehler e) {
      throw knoten.fehler(e.getMessage(), e);
    }
  }

  private static Bedingungsausdruck zeitbaustein(Yamlknoten knoten) {
    var ausdruck = ausdruck(knoten.pflicht("ausdruck"));
    if (enthaeltZeitbaustein(ausdruck)) {
      throw knoten.kind("ausdruck").fehler("Zeitbaustein enthält einen Zeitbaustein");
    }
    return ausdruck;
  }

  private static boolean enthaeltZeitbaustein(Bedingungsausdruck ausdruck) {
    return switch (ausdruck) {
      case Zeitbaustein _ -> true;
      case Und(var teile) -> teile.stream().anyMatch(Bedingungslader::enthaeltZeitbaustein);
      case Oder(var teile) -> teile.stream().anyMatch(Bedingungslader::enthaeltZeitbaustein);
      case GenauEines(var teile) -> teile.stream().anyMatch(Bedingungslader::enthaeltZeitbaustein);
      case Folge(var teile) -> teile.stream().anyMatch(Bedingungslader::enthaeltZeitbaustein);
      default -> false;
    };
  }

  private Bedingung bedingung(BedingungsId id, Yamlknoten knoten) {
    var wirkung = aufzaehlung(knoten.pflicht("wirkung"), Wirkung::valueOf);
    var praedikat =
        knoten.hat("praedikat")
            ? Optional.of(praedikat(knoten.kind("praedikat")))
            : Optional.<Praedikat>empty();
    var waechter =
        knoten.hat("waechter")
            ? Optional.of(praedikat(knoten.kind("waechter")))
            : Optional.<Praedikat>empty();
    if ((wirkung == Wirkung.ANFORDERUNG || wirkung == Wirkung.BEDINGTE_ANFORDERUNG)
        && !knoten.hat("verstoss")) {
      throw knoten.fehler("Anforderung ohne verstoss");
    }
    if (wirkung == Wirkung.BEDINGTE_ANFORDERUNG && (praedikat.isEmpty() || waechter.isEmpty())) {
      throw knoten.fehler("bedingte_anforderung braucht praedikat und waechter");
    }
    return new Bedingung(
        id,
        wirkung,
        aufzaehlung(knoten.pflicht("pruefbarkeit"), Pruefbarkeit::valueOf),
        knoten.hat("verstoss") ? Optional.of(verstoss(knoten.kind("verstoss"))) : Optional.empty(),
        praedikat,
        waechter,
        knoten.text("beschreibung"),
        knoten.text("q"));
  }

  private Verstossangabe verstoss(Yamlknoten knoten) {
    if (!knoten.knoten().isObject()) {
      return Verstossangabe.einheitlich(aufzaehlung(knoten, Verstossart::valueOf));
    }
    var zuWenig = knoten.kind("zu_wenig");
    var zuViel = knoten.kind("zu_viel");
    if (!zuWenig.vorhanden() && !zuViel.vorhanden()) {
      throw knoten.fehler("braucht zu_wenig oder zu_viel");
    }
    return new Verstossangabe(
        zuWenig.vorhanden()
            ? Optional.of(aufzaehlung(zuWenig, Verstossart::valueOf))
            : Optional.empty(),
        zuViel.vorhanden()
            ? Optional.of(aufzaehlung(zuViel, Verstossart::valueOf))
            : Optional.empty());
  }

  Praedikat praedikat(Yamlknoten knoten) {
    var art = knoten.einzigerSchluessel();
    var inhalt = knoten.kind(art);
    return switch (art) {
      case "vorhanden" -> vorhanden(inhalt);
      case "anzahl" ->
          new Praedikat.Anzahl(
              segmentpfad(inhalt.pflicht("segment")),
              bereich(inhalt),
              operator(inhalt.pflicht("op")),
              inhalt.zahl("n"));
      case "wert" -> wert(inhalt);
      case "vergleich" -> vergleich(inhalt);
      case "referenz" ->
          new Praedikat.Referenz(
              new Wertquelle.Pfad(wertpfad(inhalt.pflicht("wert")), Bereich.VORGANG),
              wertpfad(inhalt.pflicht("in_menge")),
              Bereich.VORGANG);
      case "format" -> new Praedikat.Format(format(inhalt));
      case "kennungsformat" -> new Praedikat.Kennungsformat(kennungsart(inhalt.pflicht("id")));
      case "zeitzone" -> zeitzone(inhalt);
      case "empfangszeitpunkt" -> {
        if (!inhalt.text("op").equals("<=")) {
          throw inhalt.kind("op").fehler("Empfangszeitpunkt kennt nur <=");
        }
        yield new Praedikat.Empfangszeitpunkt();
      }
      case "genau_einmal_je" -> genauEinmalJe(inhalt);
      case "anzahl_je" ->
          new Praedikat.AnzahlJe(
              Optional.of(inhalt.text("je")), Optional.empty(), inhalt.zahl("genau"), false);
      case "je_wert_genau_einmal" ->
          new Praedikat.JeWertGenauEinmal(wertpfad(inhalt.pflicht("quelle")));
      case "extern" ->
          new Praedikat.Extern(
              inhalt.text("quelle")
                  + inhalt.textOder("grund").map(grund -> ": " + grund).orElse(""));
      case "nicht_pruefbar" -> new Praedikat.NichtPruefbar(inhalt.text("grund"));
      case "alle" -> new Praedikat.Alle(teile(inhalt));
      case "eines" -> new Praedikat.Eines(teile(inhalt));
      case "keins" -> new Praedikat.Keins(teile(inhalt));
      default -> throw knoten.fehler("unbekanntes Prädikat " + art);
    };
  }

  private List<Praedikat> teile(Yamlknoten knoten) {
    if (!knoten.knoten().isArray()) {
      throw knoten.fehler("erwartet eine Liste von Prädikaten");
    }
    List<Praedikat> teile = new ArrayList<>();
    for (int i = 0; i < knoten.knoten().size(); i++) {
      teile.add(
          praedikat(
              new Yamlknoten(
                  knoten.knoten().get(i), knoten.datei(), knoten.pfad() + "[" + i + "]")));
    }
    return teile;
  }

  private Praedikat vorhanden(Yamlknoten inhalt) {
    var muster = new ArrayList<Segmentmuster>();
    var pfad = segmentpfad(inhalt.pflicht("segment"));
    var gruppe = pfad.gruppe();
    var bereich = inhalt.kind("bereich");
    if (bereich.vorhanden() && bereich.text("art").equals("irgendeine")) {
      gruppe = Optional.of(bereich.text("sg"));
      bereich.textOder("ausloeser").map(Bedingungslader::segmentmuster).ifPresent(muster::add);
    }
    inhalt.textOder("nach").map(Bedingungslader::segmentmuster).ifPresent(muster::add);
    muster.addAll(pfad.muster());
    var element =
        inhalt.hat("element")
            ? Optional.of(
                new Praedikat.Elementwert(
                    inhalt.kind("element").text("de"), inhalt.kind("element").text("wert")))
            : Optional.<Praedikat.Elementwert>empty();
    return new Praedikat.Vorhanden(new Segmentpfad(gruppe, muster), bereich(inhalt), element);
  }

  private Praedikat wert(Yamlknoten inhalt) {
    var quelle = wertquelle(inhalt.pflicht("pfad"), bereich(inhalt));
    if (inhalt.hat("laenge")) {
      return new Praedikat.Laenge(quelle, inhalt.zahl("laenge"));
    }
    if (inhalt.hat("vorhanden")) {
      return new Praedikat.Belegt(quelle);
    }
    var erlaubt =
        inhalt.hat("in")
            ? new HashSet<>(inhalt.texte("in"))
            : new HashSet<>(List.of(inhalt.text("gleich")));
    return new Praedikat.Wert(quelle, erlaubt, inhalt.hat("zeichen") ? inhalt.zahl("zeichen") : 0);
  }

  private Praedikat vergleich(Yamlknoten inhalt) {
    var art = inhalt.textOder("art");
    if (art.isPresent()) {
      var punkt = wertpfad(inhalt.pflicht("punkt"));
      return switch (art.get()) {
        case "zeitdifferenz" -> {
          var umschaltung = inhalt.pflicht("umschaltung");
          var gegen =
              inhalt.kind("gegen").knoten().isArray()
                  ? inhalt.liste("gegen").stream().map(Bedingungslader::wertpfad).toList()
                  : List.of(wertpfad(inhalt.kind("gegen")));
          yield new Praedikat.Zeitabstand(
              punkt,
              gegen,
              bereich(inhalt),
              operator(inhalt.pflicht("op")),
              inhalt.zahl("stunden"),
              umschaltung.zahl("sommer_winter"),
              umschaltung.zahl("winter_sommer"),
              zeittabelle);
        }
        case "tagesdifferenz" ->
            new Praedikat.Tagesabstand(
                punkt,
                wertpfad(inhalt.pflicht("gegen")),
                bereich(inhalt),
                new HashSet<>(inhalt.liste("erlaubt").stream().map(Yamlknoten::zahl).toList()));
        default -> throw inhalt.kind("art").fehler("unbekannte Vergleichsart " + art.get());
      };
    }
    if (inhalt.text("op").equals("alle_gleich")) {
      return new Praedikat.AlleGleich(wertpfad(inhalt.pflicht("pfad")), bereich(inhalt));
    }
    var links = inhalt.pflicht("links");
    var rechts = inhalt.pflicht("rechts");
    var operator = operator(inhalt.pflicht("op"));
    var vergleichsart =
        links.hat("stelle") || rechts.hat("stelle")
            ? Praedikat.Vergleichsart.DATUM
            : operator == Vergleichsoperator.GLEICH || operator == Vergleichsoperator.UNGLEICH
                ? Praedikat.Vergleichsart.TEXT
                : Praedikat.Vergleichsart.ZEITPUNKT;
    return new Praedikat.Vergleich(
        wertquelle(links.pflicht("pfad"), bereich(inhalt)),
        operator,
        wertquelle(rechts.pflicht("pfad"), Bereich.NACHRICHT),
        vergleichsart);
  }

  private Praedikat zeitzone(Yamlknoten inhalt) {
    if (inhalt.hat("muster")) {
      if (!inhalt.text("muster").equals("monatserster_0_uhr")) {
        throw inhalt.kind("muster").fehler("unbekanntes Zeitmuster");
      }
      return new Praedikat.Monatserster(zeittabelle);
    }
    zeitpunkt(inhalt.pflicht("tabelle_bis"));
    return switch (inhalt.text("liegt_in")) {
      case "sommerzeit" -> new Praedikat.Zeitzone(true, zeittabelle);
      case "winterzeit" -> new Praedikat.Zeitzone(false, zeittabelle);
      default -> throw inhalt.kind("liegt_in").fehler("erwartet sommerzeit oder winterzeit");
    };
  }

  private Praedikat genauEinmalJe(Yamlknoten inhalt) {
    var bezug = inhalt.text("bezug");
    var hoechstens = inhalt.wahr("nur_obergrenze");
    if (bezug.equals("UNH")) {
      return new Praedikat.AnzahlJe(Optional.empty(), Optional.empty(), 1, hoechstens);
    }
    var pfad = segmentpfad(inhalt.pflicht("bezug"));
    if (pfad.gruppe().isEmpty()) {
      throw inhalt.kind("bezug").fehler("Bezug ohne Segmentgruppe");
    }
    return new Praedikat.AnzahlJe(pfad.gruppe(), Optional.of(pfad.ziel()), 1, hoechstens);
  }

  private static Formatregel format(Yamlknoten inhalt) {
    var art = inhalt.einzigerSchluessel();
    var wert = inhalt.kind(art);
    return switch (art) {
      case "zahl" ->
          wert.wahr("beliebig")
              ? new Formatregel.Zahl()
              : new Formatregel.Zahlbereich(
                  operator(wert.pflicht("op")), new BigDecimal(wert.text("n")));
      case "nachkommastellen" -> new Formatregel.Nachkommastellen(wert.zahl("max"));
      case "ganzzahl" -> new Formatregel.Ganzzahl(wert.zahl("von"));
      case "zeichensatz" -> {
        if (!wert.text().equals("UNOC_GROSSBUCHSTABEN")) {
          throw wert.fehler("unbekannter Zeichensatz");
        }
        yield new Formatregel.Grossbuchstaben();
      }
      case "endet_mit" -> new Formatregel.Endung(wert.text());
      case "uhrzeit_hhmm" -> {
        if (!wert.text().matches("[0-2][0-9][0-5][0-9]")) {
          throw wert.fehler("erwartet HHMM");
        }
        yield new Formatregel.Ausschnitt(9, 12, wert.text());
      }
      default -> throw inhalt.fehler("unbekanntes Format " + art);
    };
  }

  private static Praedikat.Kennungsart kennungsart(Yamlknoten knoten) {
    return switch (knoten.text()) {
      case "marktlokation" -> Praedikat.Kennungsart.MARKTLOKATION;
      case "zaehlpunkt" -> Praedikat.Kennungsart.MESSLOKATION;
      case "netzlokation" -> Praedikat.Kennungsart.NETZLOKATION;
      case "tr_id" -> Praedikat.Kennungsart.TECHNISCHE_RESSOURCE;
      case "sr_id" -> Praedikat.Kennungsart.STEUERBARE_RESSOURCE;
      default -> throw knoten.fehler("unbekannte Kennungsart " + knoten.text());
    };
  }

  private static Bereich bereich(Yamlknoten inhalt) {
    var knoten = inhalt.kind("bereich");
    if (!knoten.vorhanden()) {
      return Bereich.VORGANG;
    }
    var art =
        switch (knoten.text("art")) {
          case "irgendeine" -> Bereich.Art.VORGANG;
          case "vorgang" -> Bereich.Art.VORGANG;
          case "diese" -> Bereich.Art.DIESE;
          case "keine" -> Bereich.Art.KEINE;
          case "dasselbe_segment" -> Bereich.Art.DASSELBE_SEGMENT;
          case "nachricht" -> Bereich.Art.NACHRICHT;
          case "uebertragungsdatei" -> Bereich.Art.UEBERTRAGUNGSDATEI;
          case "vorfahr_sonst_nachricht" -> Bereich.Art.VORFAHR_SONST_NACHRICHT;
          default -> throw knoten.kind("art").fehler("unbekannter Bereich");
        };
    var gruppe = art == Bereich.Art.VORGANG ? Optional.<String>empty() : knoten.textOder("sg");
    return new Bereich(art, gruppe);
  }

  private static Wertquelle wertquelle(Yamlknoten knoten, Bereich bereich) {
    var text = knoten.text();
    if (text.equals(".")) {
      return new Wertquelle.EigenerWert();
    }
    if (DATENELEMENT.matcher(text).matches()) {
      var teile = text.split("#");
      return new Wertquelle.ImSegment(teile[0], teile.length == 1 ? 1 : Integer.parseInt(teile[1]));
    }
    return new Wertquelle.Pfad(wertpfad(knoten), bereich);
  }

  private static Wertpfad wertpfad(Yamlknoten knoten) {
    try {
      return Wertpfad.aus(knoten.text());
    } catch (IllegalArgumentException e) {
      throw knoten.fehler(e.getMessage(), e);
    }
  }

  private static Segmentpfad segmentpfad(Yamlknoten knoten) {
    try {
      return Segmentpfad.aus(knoten.text());
    } catch (IllegalArgumentException e) {
      throw knoten.fehler(e.getMessage(), e);
    }
  }

  private static Segmentmuster segmentmuster(String text) {
    return Segmentmuster.aus(text);
  }

  private static Vergleichsoperator operator(Yamlknoten knoten) {
    return switch (knoten.text()) {
      case "<" -> Vergleichsoperator.KLEINER;
      case "<=" -> Vergleichsoperator.KLEINER_GLEICH;
      case "==" -> Vergleichsoperator.GLEICH;
      case "!=" -> Vergleichsoperator.UNGLEICH;
      case ">=" -> Vergleichsoperator.GROESSER_GLEICH;
      case ">" -> Vergleichsoperator.GROESSER;
      default -> throw knoten.fehler("unbekannter Operator " + knoten.text());
    };
  }

  private static Instant zeitpunkt(Yamlknoten knoten) {
    try {
      return Instant.parse(knoten.text());
    } catch (DateTimeParseException e) {
      throw knoten.fehler("kein Zeitpunkt in UTC", e);
    }
  }

  static Zeittabelle zeittabelle(Instant bis) {
    var regeln = BERLIN.getRules();
    List<Zeittabelle.Abschnitt> abschnitte = new ArrayList<>();
    var beginn = regeln.nextTransition(TABELLE_AB).getInstant();
    while (beginn.isBefore(bis)) {
      var naechste = regeln.nextTransition(beginn).getInstant();
      var ende = naechste.isAfter(bis) ? bis : naechste;
      abschnitte.add(new Zeittabelle.Abschnitt(beginn, ende, regeln.isDaylightSavings(beginn)));
      beginn = ende;
    }
    return new Zeittabelle(abschnitte);
  }

  private static <T extends Enum<T>> T aufzaehlung(
      Yamlknoten knoten, Function<String, T> nachName) {
    try {
      return nachName.apply(knoten.text().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw knoten.fehler("unbekannter Wert " + knoten.text(), e);
    }
  }
}
