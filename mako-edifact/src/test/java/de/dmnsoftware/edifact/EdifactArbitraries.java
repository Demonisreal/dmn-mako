package de.dmnsoftware.edifact;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Uebermittlungsstatus;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Tuple;

public final class EdifactArbitraries {

  private static final List<Character> SONDERZEICHEN =
      "!\"#$%&'()*+-/:;<=>?@[\\]^_`{|}~§¤°¦×".chars().mapToObj(c -> (char) c).toList();
  private static final Set<String> HUELLE = Set.of("UNA", "UNB", "UNZ", "UNH", "UNT", "UNG", "UNE");
  private static final long ERSTE_MINUTE =
      Instant.parse("2000-01-01T00:00:00Z").getEpochSecond() / 60;
  private static final long LETZTE_MINUTE =
      Instant.parse("2099-12-31T23:59:00Z").getEpochSecond() / 60;

  public record Segmentstrom(Trennzeichen trennzeichen, List<Segment> segmente) {}

  public record Interchange(
      Trennzeichen trennzeichen, Interchangekopf kopf, List<Nachrichtenprobe> nachrichten) {}

  public record Nachrichtenprobe(Nachrichtenkopf kopf, List<Segment> segmente) {}

  private EdifactArbitraries() {}

  public static Arbitrary<Trennzeichen> trennzeichen() {
    var abweichend =
        Combinators.combine(
                Arbitraries.of(SONDERZEICHEN).list().ofSize(5).uniqueElements(),
                Arbitraries.of('.', ','),
                Arbitraries.of(true, false))
            .as((zeichen, dezimal, leerzeichen) ->
                new Trennzeichen(
                    zeichen.get(0),
                    zeichen.get(1),
                    dezimal,
                    zeichen.get(2),
                    leerzeichen ? ' ' : zeichen.get(3),
                    zeichen.get(4),
                    true));
    return Arbitraries.frequencyOf(
        Tuple.of(3, Arbitraries.just(Trennzeichen.STANDARD)),
        Tuple.of(1, Arbitraries.just(Trennzeichen.STANDARD.mitUna())),
        Tuple.of(3, abweichend));
  }

  public static Arbitrary<String> komponente(Trennzeichen t) {
    var heikel =
        Arbitraries.of(
            "",
            "",
            "" + t.freigabe(),
            "" + t.freigabe() + t.freigabe(),
            "a" + t.freigabe(),
            "" + t.segmentende(),
            "" + t.freigabe() + t.segmentende(),
            "" + t.komponente(),
            "" + t.datenelement(),
            "" + t.reserviert(),
            "1" + t.dezimal() + "5");
    var frei =
        Arbitraries.strings()
            .withCharRange(' ', '~')
            .withCharRange('\u00A0', '\u00FF')
            .ofMaxLength(12);
    return Arbitraries.oneOf(heikel, frei);
  }

  public static Arbitrary<String> tag() {
    return Arbitraries.strings()
        .withCharRange('A', 'Z')
        .ofLength(1)
        .flatMap(erstes ->
            Arbitraries.strings()
                .withCharRange('A', 'Z')
                .numeric()
                .ofLength(2)
                .map(rest -> erstes + rest))
        .filter(tag -> !HUELLE.contains(tag));
  }

  public static Arbitrary<Segment> segment(Trennzeichen t) {
    var element = komponente(t).list().ofMinSize(1).ofMaxSize(4).map(Datenelement::new);
    return Combinators.combine(tag(), element.list().ofMaxSize(6)).as(Segment::new);
  }

  public static Arbitrary<Segmentstrom> segmentstrom() {
    return trennzeichen()
        .flatMap(
            t -> segment(t).list().ofMinSize(1).ofMaxSize(15).map(s -> new Segmentstrom(t, s)));
  }

  public static Arbitrary<Interchange> interchange() {
    return trennzeichen()
        .flatMap(t ->
            Combinators.combine(
                    interchangekopf(),
                    Combinators.combine(nachrichtenkopf(), segment(t).list().ofMaxSize(8))
                        .as(Nachrichtenprobe::new)
                        .list()
                        .ofMinSize(1)
                        .ofMaxSize(4))
                .as((kopf, nachrichten) -> new Interchange(t, kopf, nachrichten)));
  }

  public static Arbitrary<Interchangekopf> interchangekopf() {
    return Combinators.combine(
            marktpartner(),
            marktpartner(),
            zeitpunkt(),
            Arbitraries.strings().withChars("ABCXYZ0189ÄÖÜ-|{}!~").ofMinLength(1).ofMaxLength(14),
            Arbitraries.of("EM", "TL", "VL").optional(),
            Arbitraries.of(true, false))
        .as(Interchangekopf::new);
  }

  public static Arbitrary<Nachrichtenkopf> nachrichtenkopf() {
    return nachrichtenkopf(
        Arbitraries.of(
            Nachrichtenkennung.UTILMD,
            Nachrichtenkennung.MSCONS,
            Nachrichtenkennung.APERAK,
            Nachrichtenkennung.CONTRL,
            new Nachrichtenkennung("INVOIC", "D", "06A", "UN", "2.8")));
  }

  static Arbitrary<Nachrichtenkopf> nachrichtenkopf(Arbitrary<Nachrichtenkennung> kennung) {
    var uebermittlung =
        Combinators.combine(
                Arbitraries.integers().between(0, 99), Arbitraries.of("C", "F").optional())
            .as(Uebermittlungsstatus::new)
            .optional();
    return Combinators.combine(text(14), kennung, text(35).optional(), uebermittlung)
        .as(Nachrichtenkopf::new);
  }

  public static Arbitrary<String> text(int hoechstens) {
    return Arbitraries.strings()
        .withCharRange(' ', '~')
        .withCharRange('\u00A0', '\u00FF')
        .ofMinLength(1)
        .ofMaxLength(hoechstens);
  }

  public static Arbitrary<Instant> zeitpunkt() {
    return Arbitraries.longs()
        .between(ERSTE_MINUTE, LETZTE_MINUTE)
        .map(minute -> Instant.ofEpochSecond(minute * 60));
  }

  public static Arbitrary<MaloId> malo() {
    return Arbitraries.strings()
        .numeric()
        .ofLength(9)
        .flatMap(rest -> Arbitraries.integers().between(1, 9).map(erste -> erste + rest))
        .map(MaloId::mitPruefziffer);
  }

  public static Arbitrary<MeloId> melo() {
    return Arbitraries.strings()
        .withCharRange('0', '9')
        .withCharRange('A', 'Z')
        .ofLength(31)
        .map(rest -> new MeloId("DE" + rest));
  }

  public static Arbitrary<MarktpartnerId> marktpartner() {
    return Arbitraries.of(Vergabestelle.class).flatMap(EdifactArbitraries::marktpartner);
  }

  public static Arbitrary<MarktpartnerId> marktpartner(Vergabestelle stelle) {
    var ziffern =
        switch (stelle) {
          case BDEW ->
              Combinators.combine(
                      Arbitraries.integers().between(0, 8),
                      Arbitraries.strings().numeric().ofLength(9))
                  .as((dritte, rest) -> "99" + dritte + rest);
          case DVGW -> Arbitraries.strings().numeric().ofLength(10).map(rest -> "98" + rest);
          case GS1 -> Arbitraries.strings().numeric().ofLength(12);
        };
    return ziffern.map(zwoelf -> MarktpartnerId.mitPruefziffer(zwoelf, stelle));
  }

  public static Arbitrary<Pruefidentifikator> pruefidentifikator() {
    return Arbitraries.integers().between(10_000, 99_999).map(Pruefidentifikator::new);
  }

  public static Arbitrary<Nachricht> nachricht() {
    return Arbitraries.oneOf(utilmd(), mscons(), aperak(), contrl());
  }

  public static Arbitrary<Utilmd> utilmd() {
    var antwort = Combinators.combine(text(3), text(17)).as(Utilmd.Antwortstatus::new);
    var grund = Combinators.combine(text(3), text(3).optional()).as(Utilmd.Transaktionsgrund::new);
    var termine =
        Combinators.combine(
            zeitpunkt().optional(),
            zeitpunkt().optional(),
            datum().optional(),
            zeitpunkt().optional(),
            zeitpunkt().optional());
    var vorgang =
        Combinators.combine(
                text(35),
                pruefidentifikator(),
                grund.optional(),
                antwort.list().ofMaxSize(3),
                antwort.optional(),
                malo().list().ofMaxSize(2),
                melo().list().ofMaxSize(2),
                text(35).optional())
            .flatAs((nummer, pid, transaktionsgrund, antworten, dritter, malos, melos, bezug) ->
                Combinators.combine(
                        sequenz().list().ofMaxSize(3), beteiligter().list().ofMaxSize(3))
                    .flatAs((sequenzen, beteiligte) ->
                        termine.as((beginn, ende, uebertragungstag, inBearbeitung, naechste) ->
                            new Utilmd.Vorgang(
                                nummer,
                                pid,
                                beginn,
                                ende,
                                uebertragungstag,
                                inBearbeitung,
                                naechste,
                                transaktionsgrund,
                                antworten,
                                dritter,
                                malos,
                                melos,
                                bezug,
                                sequenzen,
                                beteiligte))));
    return Combinators.combine(
            nachrichtenkopf(Arbitraries.just(Nachrichtenkennung.UTILMD)),
            text(3),
            text(35),
            zeitpunkt(),
            marktpartner(),
            marktpartner(),
            vorgang.list().ofMaxSize(3))
        .as(Utilmd::new);
  }

  public static Arbitrary<LocalDate> datum() {
    return Arbitraries.longs()
        .between(LocalDate.of(2000, 1, 1).toEpochDay(), LocalDate.of(2099, 12, 31).toEpochDay())
        .map(LocalDate::ofEpochDay);
  }

  static Arbitrary<Utilmd.Sequenz> sequenz() {
    var wert =
        Combinators.combine(text(3), text(13).optional(), text(35).optional())
            .as(Utilmd.Merkmalswert::new);
    Arbitrary<Utilmd.Merkmal> merkmal =
        Combinators.combine(
                text(3).optional(),
                text(3).optional(),
                text(3).optional(),
                wert.list().ofMaxSize(2))
            .as((klasse, merkmalscode, auspraegung, werte) ->
                new Utilmd.Merkmal(
                    klasse.or(() -> merkmalscode.isEmpty() ? Optional.of("Z66") : Optional.empty()),
                    merkmalscode,
                    auspraegung,
                    werte));
    return Combinators.combine(
            text(3),
            Arbitraries.integers().between(1, 99).map(zahl -> Integer.toString(zahl)).optional(),
            Combinators.combine(text(35), text(3)).as(Utilmd.Produkt::new).optional(),
            merkmal.list().ofMaxSize(3))
        .as(Utilmd.Sequenz::new);
  }

  static Arbitrary<Utilmd.Beteiligter> beteiligter() {
    var name =
        Combinators.combine(
                text(70), text(70).optional().list().ofMaxSize(4), Arbitraries.of("Z01", "Z02"))
            .as((erster, weitere, struktur) -> {
              var teile = new ArrayList<String>();
              teile.add(erster);
              weitere.forEach(teil -> teile.add(teil.orElse("")));
              return new Utilmd.Name(teile, struktur);
            });
    var anschrift =
        Combinators.combine(
                text(35),
                text(35).optional().list().ofMaxSize(3),
                text(35),
                text(17).optional(),
                Arbitraries.of("DE", "AT", "NL"))
            .as((erste, weitere, ort, postleitzahl, land) -> {
              var strasse = new ArrayList<String>();
              strasse.add(erste);
              weitere.forEach(teil -> strasse.add(teil.orElse("")));
              return new Utilmd.Anschrift(strasse, ort, postleitzahl, land);
            });
    return Arbitraries.oneOf(
        Combinators.combine(Arbitraries.of("VY", "Z09"), marktpartner())
            .as(Utilmd.Beteiligter.Marktpartner::new),
        Combinators.combine(Arbitraries.of("Z09", "Z04"), name, anschrift.optional())
            .as(Utilmd.Beteiligter.Kunde::new));
  }

  public static Arbitrary<Mscons> mscons() {
    var periode = Combinators.combine(zeitpunkt(), zeitpunkt()).as(Mscons.Messperiode::new);
    Arbitrary<Mscons.Messzeit> zeit =
        Arbitraries.oneOf(periode, zeitpunkt().map(Mscons.Nutzungszeitpunkt::new));
    var menge =
        Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(0)), Tuple.of(3, Arbitraries.integers().between(1, 3)))
            .flatMap(stellen ->
                Arbitraries.bigDecimals()
                    .between(new BigDecimal("-1000000000"), new BigDecimal("1000000000"))
                    .ofScale(stellen));
    var messwert =
        Combinators.combine(
                Arbitraries.of(Mscons.Messwertstatus.class), menge, text(8).optional(), zeit)
            .as(Mscons.Messwert::new);
    var position =
        Combinators.combine(
                Arbitraries.integers().between(0, 999_999),
                text(35),
                Arbitraries.of("SRW", "Z02"),
                messwert.list().ofMaxSize(4))
            .as(Mscons.Position::new);
    Arbitrary<Meldepunkt> meldepunkt = Arbitraries.oneOf(malo(), melo());
    var messreihe =
        Combinators.combine(meldepunkt, periode.optional(), position.list().ofMaxSize(3))
            .as(Mscons.Messreihe::new);
    return Combinators.combine(
            nachrichtenkopf(Arbitraries.just(Nachrichtenkennung.MSCONS)),
            text(3),
            text(35),
            text(3),
            zeitpunkt(),
            pruefidentifikator(),
            marktpartner(),
            marktpartner())
        .flatAs((kopf, name, nummer, funktion, datum, pid, absender, empfaenger) ->
            messreihe
                .list()
                .ofMaxSize(3)
                .map(reihen ->
                    new Mscons(
                        kopf, name, nummer, funktion, datum, pid, absender, empfaenger, reihen)));
  }

  public static Arbitrary<Aperak> aperak() {
    var fehler =
        Combinators.combine(
                text(8),
                text(512).list().ofMaxSize(2),
                text(14),
                text(35),
                text(35).optional(),
                text(512).list().ofMaxSize(2))
            .as(Aperak.Anwendungsfehler::new);
    return Combinators.combine(
            nachrichtenkopf(Arbitraries.just(Nachrichtenkennung.APERAK)),
            Arbitraries.of("312", "313"),
            text(35),
            zeitpunkt(),
            text(14),
            zeitpunkt(),
            text(35).optional(),
            text(35).optional())
        .flatAs((kopf, name, nummer, datum, bezug, bezugsdatum, dokument, vorgang) ->
            Combinators.combine(marktpartner(), marktpartner(), fehler.list().ofMaxSize(3))
                .as((absender, empfaenger, anwendungsfehler) ->
                    new Aperak(
                        kopf,
                        name,
                        nummer,
                        datum,
                        bezug,
                        bezugsdatum,
                        dokument,
                        vorgang,
                        absender,
                        empfaenger,
                        anwendungsfehler)));
  }

  public static Arbitrary<Contrl> contrl() {
    var code =
        Arbitraries.integers()
            .between(0, 99)
            .optional()
            .map(zahl -> zahl.map(OptionalInt::of).orElse(OptionalInt.empty()));
    var position = Arbitraries.integers().between(1, 999);
    var stelle =
        Combinators.combine(
                position,
                position.optional().map(p -> p.map(OptionalInt::of).orElse(OptionalInt.empty())))
            .as(Contrl.Fehlerstelle::new);
    var aktion = Arbitraries.of(Contrl.Aktion.class);
    var partner =
        Arbitraries.oneOf(
            marktpartner().map(Contrl.Partnerangabe::aus),
            Combinators.combine(text(35), Arbitraries.of("", "14", "500", "X"))
                .as(Contrl.Partnerangabe::new));
    var servicesegment = Arbitraries.of("UNA", "UNB", "UNZ", "UNH", "UNT").optional();
    var uci =
        Combinators.combine(
                text(14), partner, partner, aktion, code, servicesegment, stelle.optional())
            .as(Contrl.Uebertragungsdateiantwort::new);
    var ucd =
        Combinators.combine(Arbitraries.integers().between(0, 99), stelle)
            .as(Contrl.Datenelementfehler::new);
    var ucs =
        Combinators.combine(
                Arbitraries.integers().between(1, 999_999), code, ucd.list().ofMaxSize(3))
            .as(Contrl.Segmentfehler::new);
    var ucm =
        Combinators.combine(
                text(14),
                Arbitraries.oneOf(
                    Arbitraries.of(Nachrichtenkennung.UTILMD, Nachrichtenkennung.MSCONS)
                        .map(Nachrichtenkennung::alsDatenelement),
                    text(6).list().ofMinSize(1).ofMaxSize(5).map(Datenelement::new)),
                Arbitraries.just(Contrl.Aktion.ZURUECKGEWIESEN),
                code,
                servicesegment,
                stelle.optional(),
                ucs.list().ofMaxSize(3))
            .as(Contrl.Nachrichtenantwort::new);
    return Combinators.combine(
            nachrichtenkopf(Arbitraries.just(Nachrichtenkennung.CONTRL)),
            uci,
            ucm.list().ofMaxSize(3))
        .as(Contrl::new);
  }
}
