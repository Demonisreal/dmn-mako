package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis.Ergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.AhbPruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Fehlerort;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Geschaeftsvorfall;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Huellenpruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.NichtGeprueft;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Syntaxpruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Verstoss;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Vorfallergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.time.DateTimeException;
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
import java.util.stream.Stream;

public final class Eingangsbewertung {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
  private static final DateTimeFormatter ZEITPUNKT = DateTimeFormatter.ofPattern("uuuuMMddHHmm");
  private static final int UNBEKANNTE_FORMATVERSION = 12;

  public record Eingangsnachricht(UUID id, Nachrichtenrohling rohling) {}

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

  private final Formatversionswahl wahl;
  private final Zuordnungsauskunft zuordnung;

  public Eingangsbewertung(Formatversionswahl wahl, Zuordnungsauskunft zuordnung) {
    this.wahl = wahl;
    this.zuordnung = zuordnung;
  }

  public Bewertung unlesbar(Optional<Segment> unb, List<Parserfehler> fehler, Instant jetzt) {
    if (unb.isEmpty()) {
      return klaerung(Klaerungsgrund.UNB_UNBRAUCHBAR);
    }
    if (fehler.stream()
        .anyMatch(eintrag ->
            eintrag.kennung().map(Eingangsbewertung::typ).filter("CONTRL"::equals).isPresent())) {
      return klaerung(Klaerungsgrund.CONTRL_MIT_FEHLER);
    }
    var contrlbau = new Contrlbau(antwortversion(jetzt).kennungen().get("CONTRL"));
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

  public Bewertung dublette(Segment unb, int code, Instant jetzt) {
    return syntaxfehler(
        new Contrlbau(antwortversion(jetzt).kennungen().get("CONTRL"))
            .interchangefehler("1", unb, code));
  }

  public Bewertung gelesen(
      Interchangekopf kopf,
      Segment unb,
      String mandant,
      Instant empfangenUm,
      Instant jetzt,
      String nummern,
      List<Eingangsnachricht> nachrichten) {
    var typen = nachrichten.stream().map(nachricht -> typ(nachricht.rohling())).distinct().toList();
    if (typen.contains("CONTRL")) {
      return eingehendeContrl(kopf, nachrichten);
    }
    var huelle =
        Huellenpruefer.pruefe(nachrichten.stream().map(Eingangsnachricht::rohling).toList());
    if (huelle.isPresent()) {
      return klaerung(Klaerungsgrund.HUELLREGEL_VERLETZT);
    }
    var syntax = syntax(kopf, nachrichten, unb, jetzt);
    if (syntax.isPresent()) {
      return syntax.get();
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
    return ahb(kopf, unb, mandant, empfangenUm, jetzt, nummern, nachrichten);
  }

  private Bewertung ahb(
      Interchangekopf kopf,
      Segment unb,
      String mandant,
      Instant empfangenUm,
      Instant jetzt,
      String nummern,
      List<Eingangsnachricht> nachrichten) {
    var antwortversion = antwortversion(jetzt);
    var erc = antwortversion.antwort().erc();
    List<Aperakbau.Fehler> fehler = new ArrayList<>();
    List<Aperakbau.Anerkennung> anerkennungen = new ArrayList<>();
    List<Nachrichtenbewertung> bewertungen = new ArrayList<>();
    for (var nachricht : nachrichten) {
      var rohling = nachricht.rohling();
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
          fehler.add(
              new Aperakbau.Fehler(referenz, dokument, Optional.empty(), code, verstoss.ort()));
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
                      new Fehlerort("Prüfidentifikator")));
              vorfaelle.add(bewertet(vorfall, Ausgang.ABGELEHNT, List.of(code.erc())));
            }
            case Vorfallergebnis.Geprueft(var _, var befund) -> {
              verstoesse.addAll(befund.verstoesse());
              offen.addAll(befund.nichtGeprueft());
              List<String> codes = new ArrayList<>();
              for (var verstoss : befund.verstoesse()) {
                var code = erc.fuer(verstoss.art());
                codes.add(code.erc());
                fehler.add(
                    new Aperakbau.Fehler(referenz, dokument, vorgangsnummer, code, verstoss.ort()));
              }
              if (codes.isEmpty()) {
                var zugeordnet = zuordnung(kopf, mandant, vorfall, empfangenUm);
                if (zugeordnet instanceof Zuordnungsbefund.NichtZugeordnet(var code)) {
                  codes.add(code);
                  fehler.add(
                      new Aperakbau.Fehler(
                          referenz,
                          dokument,
                          vorgangsnummer,
                          new ErcZuordnung.Fehlercode(code, false),
                          new Fehlerort("Vorgang")));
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
      var ergebnis =
          vorfaelle.stream().anyMatch(vorfall -> vorfall.ausgang() == Ausgang.ABGELEHNT)
              ? Ergebnis.AHB_FEHLER
              : vorfaelle.stream().allMatch(vorfall -> vorfall.ausgang() == Ausgang.KLAERUNG)
                  ? Ergebnis.KLAERUNG
                  : Ergebnis.VERARBEITBAR;
      bewertungen.add(
          new Nachrichtenbewertung(
              nachricht.id(),
              typ,
              Optional.of(version),
              ergebnis,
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

  private Optional<Bewertung> syntax(
      Interchangekopf kopf, List<Eingangsnachricht> nachrichten, Segment unb, Instant jetzt) {
    List<Contrlbau.Nachrichtenfehler> fehler = new ArrayList<>();
    for (var nachricht : nachrichten) {
      var rohling = nachricht.rohling();
      var kennung = rohling.kopf().kennung().alsDatenelement();
      var version = version(kopf, nachricht);
      if (version.isEmpty()) {
        fehler.add(
            new Contrlbau.Nachrichtenfehler(
                rohling.kopf().referenz(),
                kennung,
                OptionalInt.of(UNBEKANNTE_FORMATVERSION),
                List.of()));
        continue;
      }
      if (version.get().regeln(typ(rohling)).isEmpty()) {
        continue;
      }
      var befunde = new Syntaxpruefer(version.get()).pruefe(rohling).befunde();
      if (!befunde.isEmpty()) {
        fehler.add(
            new Contrlbau.Nachrichtenfehler(
                rohling.kopf().referenz(),
                kennung,
                OptionalInt.empty(),
                befunde.stream().map(Contrlbau.Segmentbefund::von).toList()));
      }
    }
    if (fehler.isEmpty()) {
      return Optional.empty();
    }
    var contrlbau = new Contrlbau(antwortversion(jetzt).kennungen().get("CONTRL"));
    return Optional.of(syntaxfehler(contrlbau.nachrichtenfehler("1", unb, fehler)));
  }

  private Bewertung eingehendeContrl(Interchangekopf kopf, List<Eingangsnachricht> nachrichten) {
    var leser = new Nachrichtenleser(Trennzeichen.STANDARD);
    boolean abgelehnt =
        nachrichten.stream()
            .map(nachricht -> leser.lesen(nachricht.rohling()))
            .filter(Contrl.class::isInstance)
            .map(Contrl.class::cast)
            .anyMatch(contrl ->
                contrl.antwort().aktion() == Contrl.Aktion.ZURUECKGEWIESEN
                    || !contrl.nachrichten().isEmpty());
    var bewertungen =
        nachrichten.stream()
            .map(nachricht ->
                new Nachrichtenbewertung(
                    nachricht.id(),
                    typ(nachricht.rohling()),
                    version(kopf, nachricht),
                    abgelehnt ? Ergebnis.KLAERUNG : Ergebnis.VERARBEITBAR,
                    List.of(),
                    List.of(),
                    List.of(),
                    false))
            .toList();
    return new Bewertung(
        new Antwortentscheidung.KeineAntwort(),
        abgelehnt ? Ergebnis.KLAERUNG : Ergebnis.VERARBEITBAR,
        abgelehnt ? Optional.of(Klaerungsgrund.CONTRL_MIT_FEHLER) : Optional.empty(),
        bewertungen);
  }

  private Zuordnungsbefund zuordnung(
      Interchangekopf kopf, String mandant, Geschaeftsvorfall vorfall, Instant empfangenUm) {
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
    return zuordnung.pruefe(
        mandant,
        Pruefidentifikator.aus(vorfall.pruefidentifikator().orElseThrow()),
        kopf.absender(),
        bezugsvorgang,
        malo,
        stichtag);
  }

  private Optional<Formatversion> version(Interchangekopf kopf, Eingangsnachricht nachricht) {
    return wahl.waehle(nachricht.rohling().kopf().kennung(), kopf.erstellt());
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
