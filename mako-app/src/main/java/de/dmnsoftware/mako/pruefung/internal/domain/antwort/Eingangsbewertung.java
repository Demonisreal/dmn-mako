package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Syntaxfehlercode;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis.Ergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.AhbPruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Fehlerort;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Geschaeftsvorfall;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Huelleneintrag;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Huellenpruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.NichtGeprueft;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Syntaxpruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Verstoss;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Vorfallergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

public final class Eingangsbewertung {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
  private static final DateTimeFormatter ZEITPUNKT = DateTimeFormatter.ofPattern("uuuuMMddHHmm");
  private static final int UNBEKANNTE_FORMATVERSION = 12;
  private static final String OHNE_AUSKUNFT = "keine Zuordnungsauskunft angeschlossen";

  public record Eingangsnachricht(UUID id, Nachrichtenkennung kennung) {}

  public record Parserfehler(
      Ebene ebene,
      int code,
      Optional<String> referenz,
      Optional<Datenelement> kennung,
      int segmentposition,
      int elementposition,
      int komponentenposition) {}

  public enum Ausgang {
    ANERKANNT,
    ABGELEHNT,
    KLAERUNG
  }

  public record Vorfallbewertung(
      int position,
      Optional<String> vorgangsnummer,
      Optional<String> pruefidentifikator,
      Ausgang ausgang,
      List<String> fehlercodes) {

    public Vorfallbewertung {
      fehlercodes = List.copyOf(fehlercodes);
    }
  }

  public record Nachrichtenbewertung(
      UUID nachricht,
      String typ,
      Optional<Formatversion> version,
      Ergebnis ergebnis,
      List<Verstoss> verstoesse,
      List<NichtGeprueft> nichtGeprueft,
      List<Vorfallbewertung> vorfaelle,
      boolean kopffehler) {

    public Nachrichtenbewertung {
      verstoesse = List.copyOf(verstoesse);
      nichtGeprueft = List.copyOf(nichtGeprueft);
      vorfaelle = List.copyOf(vorfaelle);
    }
  }

  public record Bewertung(
      Antwortentscheidung antwort,
      Ergebnis gesamt,
      Optional<Klaerungsgrund> klaerung,
      List<Nachrichtenbewertung> nachrichten) {

    public Bewertung {
      nachrichten = List.copyOf(nachrichten);
    }
  }

  private static final class Zeitueberschreitung extends RuntimeException {

    Zeitueberschreitung() {
      super(null, null, false, false);
    }
  }

  private final Formatversionswahl wahl;
  private final Optional<Zuordnungsauskunft> zuordnung;
  private final Clock uhr;
  private final Duration pruefzeit;

  public Eingangsbewertung(
      Formatversionswahl wahl,
      Optional<Zuordnungsauskunft> zuordnung,
      Clock uhr,
      Duration pruefzeit) {
    this.wahl = wahl;
    this.zuordnung = zuordnung;
    this.uhr = uhr;
    this.pruefzeit = pruefzeit;
  }

  public Bewertung abgebrochen(Klaerungsgrund grund) {
    return klaerung(grund);
  }

  public Bewertung unlesbar(
      Optional<Segment> unb, Optional<String> typ, List<Parserfehler> fehler, Instant jetzt) {
    if (unb.isEmpty()) {
      return klaerung(Klaerungsgrund.UNB_UNBRAUCHBAR);
    }
    if (typ.filter("CONTRL"::equals).isPresent()
        || fehler.stream()
            .anyMatch(eintrag ->
                eintrag
                    .kennung()
                    .map(Eingangsbewertung::typ)
                    .filter("CONTRL"::equals)
                    .isPresent())) {
      return klaerung(Klaerungsgrund.CONTRL_MIT_FEHLER);
    }
    var contrlbau = contrlbau(jetzt);
    var dateiebene = fehler.stream().filter(eintrag -> eintrag.ebene() == Ebene.UCI).findFirst();
    if (dateiebene.isPresent()) {
      return syntaxfehler(contrlbau.interchangefehler("1", unb.get(), dateiebene.get().code()));
    }
    Map<String, List<Parserfehler>> jeNachricht = new LinkedHashMap<>();
    fehler.forEach(eintrag ->
        jeNachricht
            .computeIfAbsent(eintrag.referenz().orElse(""), _ -> new ArrayList<>())
            .add(eintrag));
    List<Contrlbau.Nachrichtenfehler> nachrichtenfehler = new ArrayList<>();
    jeNachricht.forEach((referenz, eintraege) -> {
      var nachrichtencode =
          eintraege.stream()
              .filter(eintrag -> eintrag.ebene() == Ebene.UCM)
              .mapToInt(Parserfehler::code)
              .findFirst();
      var befunde =
          eintraege.stream()
              .filter(eintrag -> eintrag.ebene() == Ebene.UCS || eintrag.ebene() == Ebene.UCD)
              .map(eintrag ->
                  new Contrlbau.Segmentbefund(
                      eintrag.ebene(),
                      eintrag.code(),
                      eintrag.segmentposition(),
                      eintrag.elementposition(),
                      eintrag.komponentenposition()))
              .toList();
      nachrichtenfehler.add(
          new Contrlbau.Nachrichtenfehler(
              referenz, eintraege.getFirst().kennung().orElseThrow(), nachrichtencode, befunde));
    });
    return syntaxfehler(contrlbau.nachrichtenfehler("1", unb.get(), nachrichtenfehler));
  }

  public Bewertung gelesen(
      Interchangekopf kopf,
      Segment unb,
      boolean dublette,
      String mandant,
      Instant empfangenUm,
      Instant jetzt,
      String nummern,
      List<Eingangsnachricht> nachrichten,
      Function<UUID, Nachrichtenrohling> laden) {
    var typen =
        nachrichten.stream().map(nachricht -> nachricht.kennung().typ()).distinct().toList();
    if (typen.contains("CONTRL")) {
      return typen.size() > 1
          ? klaerung(Klaerungsgrund.HUELLREGEL_VERLETZT)
          : eingehendeContrl(kopf, dublette, nachrichten, laden);
    }
    if (dublette) {
      return syntaxfehler(
          contrlbau(jetzt)
              .interchangefehler(
                  "1", unb, Syntaxfehlercode.fuer(EdifactSyntaxFehler.Grund.DUBLETTE, Ebene.UCI)));
    }
    var bis = uhr.instant().plus(pruefzeit);
    try {
      List<Huelleneintrag> huelle = new ArrayList<>();
      List<Contrlbau.Nachrichtenfehler> fehler = new ArrayList<>();
      for (var nachricht : nachrichten) {
        pruefeZeit(bis);
        var rohling = laden.apply(nachricht.id());
        huelle.add(Huelleneintrag.von(rohling));
        syntaxfehler(rohling, version(kopf, nachricht)).ifPresent(fehler::add);
      }
      if (Huellenpruefer.pruefe(huelle).isPresent()) {
        return klaerung(Klaerungsgrund.HUELLREGEL_VERLETZT);
      }
      if (!fehler.isEmpty()) {
        return syntaxfehler(contrlbau(jetzt).nachrichtenfehler("1", unb, fehler));
      }
      if (typen.equals(List.of("APERAK"))) {
        return new Bewertung(
            new Antwortentscheidung.KeineAntwort(),
            Ergebnis.VERARBEITBAR,
            Optional.empty(),
            nachrichten.stream()
                .map(nachricht ->
                    new Nachrichtenbewertung(
                        nachricht.id(),
                        "APERAK",
                        version(kopf, nachricht),
                        Ergebnis.VERARBEITBAR,
                        List.of(),
                        List.of(),
                        List.of(),
                        false))
                .toList());
      }
      return ahb(kopf, unb, mandant, empfangenUm, jetzt, nummern, nachrichten, laden, bis);
    } catch (Zeitueberschreitung e) {
      return klaerung(Klaerungsgrund.PRUEFZEIT_UEBERSCHRITTEN);
    }
  }

  private Optional<Contrlbau.Nachrichtenfehler> syntaxfehler(
      Nachrichtenrohling rohling, Optional<Formatversion> version) {
    var kennung = rohling.kopf().kennung().alsDatenelement();
    var referenz = rohling.kopf().referenz();
    if (version.isEmpty()) {
      return Optional.of(
          new Contrlbau.Nachrichtenfehler(
              referenz, kennung, OptionalInt.of(UNBEKANNTE_FORMATVERSION), List.of()));
    }
    if (version.get().regeln(typ(rohling)).isEmpty()) {
      return Optional.empty();
    }
    var befunde = new Syntaxpruefer(version.get()).pruefe(rohling).befunde();
    if (befunde.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        new Contrlbau.Nachrichtenfehler(
            referenz,
            kennung,
            OptionalInt.empty(),
            befunde.stream().map(Contrlbau.Segmentbefund::von).toList()));
  }

  private Bewertung ahb(
      Interchangekopf kopf,
      Segment unb,
      String mandant,
      Instant empfangenUm,
      Instant jetzt,
      String nummern,
      List<Eingangsnachricht> nachrichten,
      Function<UUID, Nachrichtenrohling> laden,
      Instant bis) {
    var antwortversion = antwortversion(jetzt);
    var erc = antwortversion.antwort().erc();
    List<Aperakbau.Fehler> fehler = new ArrayList<>();
    List<Aperakbau.Anerkennung> anerkennungen = new ArrayList<>();
    List<Nachrichtenbewertung> bewertungen = new ArrayList<>();
    for (var nachricht : nachrichten) {
      pruefeZeit(bis);
      var rohling = laden.apply(nachricht.id());
      var typ = typ(rohling);
      var version = version(kopf, nachricht).orElseThrow();
      var syntax = new Syntaxpruefer(version).pruefe(rohling);
      var ahb =
          new AhbPruefer(version, unb, empfangenUm, Trennzeichen.STANDARD).pruefe(typ, syntax);
      var referenz = rohling.kopf().referenz();
      var dokument = dokumentennummer(rohling);
      List<Verstoss> verstoesse = new ArrayList<>(ahb.kopf().verstoesse());
      List<NichtGeprueft> offen = new ArrayList<>(ahb.kopf().nichtGeprueft());
      List<Vorfallbewertung> vorfaelle = new ArrayList<>();
      boolean kopffehler = !ahb.kopf().verstoesse().isEmpty();
      if (kopffehler) {
        var codes = new ArrayList<String>();
        for (var verstoss : ahb.kopf().verstoesse()) {
          var code = erc.fuer(verstoss.art());
          codes.add(code.erc());
          fehler.add(fehler(referenz, dokument, Optional.empty(), code, verstoss));
        }
        for (var vorfall : syntax.geschaeftsvorfaelle()) {
          vorfaelle.add(
              new Vorfallbewertung(
                  vorfall.position(),
                  vorfall.vorgangsnummer(),
                  vorfall.pruefidentifikator(),
                  Ausgang.ABGELEHNT,
                  codes));
        }
      } else {
        for (var ergebnis : ahb.vorfaelle()) {
          var vorfall = ergebnis.vorfall();
          var vorgangsnummer =
              typ.equals("UTILMD") ? vorfall.vorgangsnummer() : Optional.<String>empty();
          switch (ergebnis) {
            case Vorfallergebnis.OhneSchablone _ ->
                vorfaelle.add(bewertet(vorfall, Ausgang.KLAERUNG, List.of()));
            case Vorfallergebnis.NichtVerarbeitet _ -> {
              var code = erc.fuer(Verstossart.PID_NICHT_VERARBEITET);
              fehler.add(
                  new Aperakbau.Fehler(
                      referenz,
                      dokument,
                      vorgangsnummer,
                      code,
                      new Fehlerort("Prüfidentifikator"),
                      List.of()));
              vorfaelle.add(bewertet(vorfall, Ausgang.ABGELEHNT, List.of(code.erc())));
            }
            case Vorfallergebnis.Geprueft(var _, var befund) -> {
              verstoesse.addAll(befund.verstoesse());
              offen.addAll(befund.nichtGeprueft());
              List<String> codes = new ArrayList<>();
              for (var verstoss : befund.verstoesse()) {
                var code = erc.fuer(verstoss.art());
                codes.add(code.erc());
                fehler.add(fehler(referenz, dokument, vorgangsnummer, code, verstoss));
              }
              if (codes.isEmpty()) {
                pruefeZeit(bis);
                switch (zuordnung(kopf, mandant, vorfall, empfangenUm)) {
                  case Zuordnungsbefund.NichtZugeordnet(var code) -> {
                    codes.add(code);
                    fehler.add(
                        new Aperakbau.Fehler(
                            referenz,
                            dokument,
                            vorgangsnummer,
                            new ErcZuordnung.Fehlercode(code, false),
                            new Fehlerort("Vorgang"),
                            List.of()));
                  }
                  case Zuordnungsbefund.NichtGeprueft(var grund) ->
                      offen.add(
                          new NichtGeprueft(
                              vorfall.position(), Optional.empty(), "Zuordnung", grund));
                  case Zuordnungsbefund.Zugeordnet _ -> {}
                }
              }
              if (codes.isEmpty()) {
                anerkennungen.add(new Aperakbau.Anerkennung(referenz, dokument, vorgangsnummer));
                vorfaelle.add(bewertet(vorfall, Ausgang.ANERKANNT, List.of()));
              } else {
                vorfaelle.add(bewertet(vorfall, Ausgang.ABGELEHNT, codes));
              }
            }
          }
        }
      }
      bewertungen.add(
          new Nachrichtenbewertung(
              nachricht.id(),
              typ,
              Optional.of(version),
              gesamt(vorfaelle.stream().map(Vorfallbewertung::ausgang).toList()),
              verstoesse,
              offen,
              vorfaelle,
              kopffehler));
    }
    var aperakbau = new Aperakbau(antwortversion.kennungen().get("APERAK"));
    var fehlermeldung = aperakbau.fehlermeldung(bezug(kopf, jetzt, nummern + "F"), fehler);
    var anerkannt = aperakbau.anerkennungen(bezug(kopf, jetzt, nummern + "A"), anerkennungen);
    Antwortentscheidung antwort =
        fehlermeldung.isEmpty() && anerkannt.isEmpty()
            ? new Antwortentscheidung.KeineAntwort()
            : new Antwortentscheidung.AperakdateienSenden(fehlermeldung, anerkannt);
    var gesamt =
        bewertungen.stream().anyMatch(bewertung -> bewertung.ergebnis() == Ergebnis.AHB_FEHLER)
            ? Ergebnis.AHB_FEHLER
            : bewertungen.stream().allMatch(bewertung -> bewertung.ergebnis() == Ergebnis.KLAERUNG)
                ? Ergebnis.KLAERUNG
                : Ergebnis.VERARBEITBAR;
    return new Bewertung(antwort, gesamt, Optional.empty(), bewertungen);
  }

  private static Aperakbau.Fehler fehler(
      String referenz,
      String dokument,
      Optional<String> vorgangsnummer,
      ErcZuordnung.Fehlercode code,
      Verstoss verstoss) {
    var information =
        verstoss.art() == Verstossart.ZEITINTERVALL_NEGATIV
            ? verstoss.ort().teile()
            : List.<String>of();
    return new Aperakbau.Fehler(
        referenz, dokument, vorgangsnummer, code, verstoss.ort(), information);
  }

  private static Ergebnis gesamt(List<Ausgang> ausgaenge) {
    if (ausgaenge.contains(Ausgang.ABGELEHNT)) {
      return Ergebnis.AHB_FEHLER;
    }
    return ausgaenge.stream().allMatch(Ausgang.KLAERUNG::equals)
        ? Ergebnis.KLAERUNG
        : Ergebnis.VERARBEITBAR;
  }

  private Bewertung eingehendeContrl(
      Interchangekopf kopf,
      boolean dublette,
      List<Eingangsnachricht> nachrichten,
      Function<UUID, Nachrichtenrohling> laden) {
    var leser = new Nachrichtenleser(Trennzeichen.STANDARD);
    boolean abgelehnt = dublette;
    List<Nachrichtenbewertung> bewertungen = new ArrayList<>();
    for (var nachricht : nachrichten) {
      var version = version(kopf, nachricht);
      boolean fehlerhaft = version.isEmpty() || abgelehnt(leser, laden.apply(nachricht.id()));
      abgelehnt |= fehlerhaft;
      bewertungen.add(
          new Nachrichtenbewertung(
              nachricht.id(),
              "CONTRL",
              version,
              fehlerhaft ? Ergebnis.KLAERUNG : Ergebnis.VERARBEITBAR,
              List.of(),
              List.of(),
              List.of(),
              false));
    }
    return new Bewertung(
        new Antwortentscheidung.KeineAntwort(),
        abgelehnt ? Ergebnis.KLAERUNG : Ergebnis.VERARBEITBAR,
        abgelehnt ? Optional.of(Klaerungsgrund.CONTRL_MIT_FEHLER) : Optional.empty(),
        bewertungen);
  }

  private static boolean abgelehnt(Nachrichtenleser leser, Nachrichtenrohling rohling) {
    try {
      return leser.lesen(rohling) instanceof Contrl contrl
          && (contrl.antwort().aktion() == Contrl.Aktion.ZURUECKGEWIESEN
              || !contrl.nachrichten().isEmpty());
    } catch (IllegalArgumentException | EdifactSyntaxFehler e) {
      return true;
    }
  }

  private Zuordnungsbefund zuordnung(
      Interchangekopf kopf, String mandant, Geschaeftsvorfall vorfall, Instant empfangenUm) {
    if (zuordnung.isEmpty()) {
      return new Zuordnungsbefund.NichtGeprueft(OHNE_AUSKUNFT);
    }
    var segmente = vorfall.instanz().alleSegmente().map(vorkommen -> vorkommen.segment()).toList();
    var bezugsvorgang =
        segmente.stream()
            .filter(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("TN"))
            .map(segment -> segment.komponente(0, 1))
            .findFirst();
    var malo =
        segmente.stream()
            .filter(segment -> segment.tag().equals("LOC") && segment.qualifier().equals("Z16"))
            .map(segment -> segment.komponente(1, 0))
            .flatMap(text -> {
              try {
                return Stream.of(new MaloId(text));
              } catch (IllegalArgumentException e) {
                return Stream.empty();
              }
            })
            .findFirst();
    var stichtag =
        segmente.stream()
            .filter(segment -> segment.tag().equals("DTM"))
            .filter(segment -> segment.qualifier().equals("92") || segment.qualifier().equals("93"))
            .map(segment -> segment.komponente(0, 1))
            .flatMap(text -> datum(text).stream())
            .findFirst()
            .orElse(LocalDate.ofInstant(empfangenUm, BERLIN));
    return zuordnung
        .get()
        .pruefe(
            mandant,
            Pruefidentifikator.aus(vorfall.pruefidentifikator().orElseThrow()),
            kopf.absender(),
            bezugsvorgang,
            malo,
            stichtag);
  }

  private void pruefeZeit(Instant bis) {
    if (uhr.instant().isAfter(bis)) {
      throw new Zeitueberschreitung();
    }
  }

  private Optional<Formatversion> version(Interchangekopf kopf, Eingangsnachricht nachricht) {
    return wahl.waehle(nachricht.kennung(), kopf.erstellt());
  }

  private Contrlbau contrlbau(Instant jetzt) {
    return new Contrlbau(antwortversion(jetzt).kennungen().get("CONTRL"));
  }

  private Formatversion antwortversion(Instant jetzt) {
    return wahl.gueltig(jetzt)
        .orElseThrow(() -> new IllegalStateException("Kein Regelstand gilt am " + jetzt));
  }

  private static Aperakbau.Bezug bezug(Interchangekopf kopf, Instant jetzt, String nummern) {
    return new Aperakbau.Bezug(
        kopf.empfaenger(), kopf.absender(), kopf.referenz(), kopf.erstellt(), jetzt, nummern);
  }

  private static Vorfallbewertung bewertet(
      Geschaeftsvorfall vorfall, Ausgang ausgang, List<String> codes) {
    return new Vorfallbewertung(
        vorfall.position(), vorfall.vorgangsnummer(), vorfall.pruefidentifikator(), ausgang, codes);
  }

  private static Bewertung klaerung(Klaerungsgrund grund) {
    return new Bewertung(
        new Antwortentscheidung.KeineAntwort(), Ergebnis.KLAERUNG, Optional.of(grund), List.of());
  }

  private static Bewertung syntaxfehler(Contrl contrl) {
    return new Bewertung(
        new Antwortentscheidung.ContrlSenden(contrl),
        Ergebnis.SYNTAXFEHLER,
        Optional.empty(),
        List.of());
  }

  private static String typ(Nachrichtenrohling rohling) {
    return rohling.kopf().kennung().typ();
  }

  private static String typ(Datenelement kennung) {
    return kennung.komponente(0);
  }

  private static String dokumentennummer(Nachrichtenrohling rohling) {
    return rohling.segmente().stream()
        .map(GelesenesSegment::segment)
        .filter(segment -> segment.tag().equals("BGM"))
        .map(segment -> segment.komponente(1, 0))
        .filter(nummer -> !nummer.isEmpty())
        .findFirst()
        .orElse(rohling.kopf().referenz());
  }

  private static Optional<LocalDate> datum(String wert) {
    if (wert.length() < 13) {
      return Optional.empty();
    }
    try {
      var zeitpunkt =
          LocalDateTime.parse(wert.substring(0, 12), ZEITPUNKT)
              .toInstant(ZoneOffset.of(wert.substring(12)));
      return Optional.of(LocalDate.ofInstant(zeitpunkt, BERLIN));
    } catch (DateTimeException e) {
      return Optional.empty();
    }
  }
}
