package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

final class Lesezeiger {

  private static final Pattern DTM_303 = Pattern.compile("([0-9]{12})([+-][0-9]{2})");
  private static final DateTimeFormatter DTM_303_ZEIT =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withResolverStyle(ResolverStyle.STRICT);
  private static final Pattern DTM_102 = Pattern.compile("[0-9]{8}");
  private static final DateTimeFormatter DTM_102_DATUM =
      DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
  private static final Pattern ZAHL_PUNKT = Pattern.compile("-?[0-9]+([.][0-9]+)?");
  private static final Pattern ZAHL_KOMMA = Pattern.compile("-?[0-9]+(,[0-9]+)?");
  private static final int ZAHL_LAENGE = 35;

  record Belegkopf(String name, String nummer, String funktion, Instant datum) {}

  private final Nachrichtenrohling rohling;
  private final Trennzeichen trennzeichen;
  private final List<GelesenesSegment> segmente;
  private int index;
  private MarktpartnerId absender;
  private MarktpartnerId empfaenger;

  Lesezeiger(Nachrichtenrohling rohling, Trennzeichen trennzeichen) {
    this.rohling = rohling;
    this.trennzeichen = trennzeichen;
    this.segmente = rohling.segmente();
  }

  boolean amEnde() {
    return index >= segmente.size();
  }

  boolean steht(String tag) {
    return !amEnde() && segment().tag().equals(tag);
  }

  boolean steht(String tag, String qualifier) {
    return steht(tag) && segment().qualifier().equals(qualifier);
  }

  String kennzeichen() {
    return segment().tag() + "+" + segment().qualifier();
  }

  void weiter() {
    index++;
  }

  void ueberspringeBis(String tag) {
    while (!amEnde() && !steht(tag)) {
      weiter();
    }
  }

  void erwarte(String tag) {
    if (!steht(tag)) {
      throw amEnde() ? fehlt(tag) : unerwartet(tag);
    }
  }

  void erwarte(String tag, String qualifier) {
    if (!steht(tag, qualifier)) {
      throw amEnde() ? fehlt(tag + "+" + qualifier) : unerwartet(tag + "+" + qualifier);
    }
  }

  Belegkopf belegkopf(boolean mitFunktion) {
    erwarte("BGM");
    var name = text(0, 0);
    var nummer = text(1, 0);
    var funktion = mitFunktion ? text(2, 0) : "";
    weiter();
    erwarte("DTM", "137");
    var datum = zeitpunkt();
    weiter();
    return new Belegkopf(name, nummer, funktion, datum);
  }

  void merkePartner() {
    if (steht("NAD", "MS")) {
      absender = marktpartner(1, 2, Vergabestelle::ausNadCode);
    } else if (steht("NAD", "MR")) {
      empfaenger = marktpartner(1, 2, Vergabestelle::ausNadCode);
    }
  }

  MarktpartnerId absender() {
    if (absender == null) {
      throw fehlt("NAD+MS");
    }
    return absender;
  }

  MarktpartnerId empfaenger() {
    if (empfaenger == null) {
      throw fehlt("NAD+MR");
    }
    return empfaenger;
  }

  String text(int element, int komponente) {
    var text = segment().komponente(element, komponente);
    if (text.isEmpty()) {
      throw fehler(Grund.PFLICHTANGABE_FEHLT, "", element, komponente);
    }
    return text;
  }

  Datenelement element(int element) {
    return segment().element(element).gekuerzt();
  }

  Optional<String> optional(int element, int komponente) {
    return Optional.of(segment().komponente(element, komponente)).filter(text -> !text.isEmpty());
  }

  <T> T umwandeln(int element, int komponente, Function<String, T> umwandlung) {
    var text = text(element, komponente);
    try {
      return umwandlung.apply(text);
    } catch (IllegalArgumentException e) {
      throw fehler(Grund.WERT_UNGUELTIG, e.getMessage(), element, komponente);
    } catch (DateTimeException e) {
      throw fehler(Grund.WERT_UNGUELTIG, "kein gültiger Zeitpunkt", element, komponente);
    }
  }

  Instant zeitpunkt() {
    if (!segment().komponente(0, 2).equals("303")) {
      throw fehler(Grund.WERT_UNGUELTIG, "nur Format 303 abgebildet", 0, 2);
    }
    var treffer = DTM_303.matcher(text(0, 1));
    if (!treffer.matches()) {
      throw fehler(Grund.WERT_UNGUELTIG, "erwartet JJJJMMTTHHMM?+00", 0, 1);
    }
    try {
      return LocalDateTime.parse(treffer.group(1), DTM_303_ZEIT)
          .toInstant(ZoneOffset.of(treffer.group(2)));
    } catch (DateTimeException e) {
      throw fehler(Grund.WERT_UNGUELTIG, "kein gültiger Zeitpunkt", 0, 1);
    }
  }

  LocalDate datum() {
    if (!segment().komponente(0, 2).equals("102")) {
      throw fehler(Grund.WERT_UNGUELTIG, "erwartet Format 102", 0, 2);
    }
    var text = text(0, 1);
    if (!DTM_102.matcher(text).matches()) {
      throw fehler(Grund.WERT_UNGUELTIG, "erwartet JJJJMMTT", 0, 1);
    }
    try {
      return LocalDate.parse(text, DTM_102_DATUM);
    } catch (DateTimeException e) {
      throw fehler(Grund.WERT_UNGUELTIG, "kein gültiges Datum", 0, 1);
    }
  }

  BigDecimal zahl(int element, int komponente) {
    var text = text(element, komponente);
    char dezimal = trennzeichen.dezimal();
    var passend = dezimal == '.' ? ZAHL_PUNKT : ZAHL_KOMMA;
    var anderes = dezimal == '.' ? ZAHL_KOMMA : ZAHL_PUNKT;
    if (!passend.matcher(text).matches()) {
      throw fehler(
          anderes.matcher(text).matches() ? Grund.DEZIMALZEICHEN_FALSCH : Grund.WERT_UNGUELTIG,
          "keine Zahl mit Dezimalzeichen " + dezimal,
          element,
          komponente);
    }
    if (text.length() > ZAHL_LAENGE) {
      throw fehler(
          Grund.WERT_UNGUELTIG, "höchstens " + ZAHL_LAENGE + " Zeichen", element, komponente);
    }
    return new BigDecimal(text.replace(dezimal, '.'));
  }

  int ganzzahl(int element, int komponente, int stellen) {
    var text = text(element, komponente);
    if (text.length() > stellen || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
      throw fehler(Grund.WERT_UNGUELTIG, "erwartet n.." + stellen, element, komponente);
    }
    return Integer.parseInt(text);
  }

  int position(int element, int komponente, int stellen) {
    int position = ganzzahl(element, komponente, stellen);
    if (position == 0) {
      throw fehler(Grund.WERT_UNGUELTIG, "Positionen beginnen bei 1", element, komponente);
    }
    return position;
  }

  MarktpartnerId marktpartner(
      int element, int codeKomponente, Function<String, Vergabestelle> vergabestelle) {
    text(element, 0);
    var stelle = umwandeln(element, codeKomponente, vergabestelle);
    return umwandeln(element, 0, id -> new MarktpartnerId(id, stelle));
  }

  EdifactSyntaxFehler fehlt(String was) {
    int verarbeitet = Math.min(index, segmente.size());
    var vorher = verarbeitet == 0 ? rohling.unh() : segmente.get(verarbeitet - 1);
    return imKontext(
        new EdifactSyntaxFehler(
            Grund.PFLICHTANGABE_FEHLT, was + " fehlt", vorher, trennzeichen, 0, 0),
        verarbeitet + 1);
  }

  EdifactSyntaxFehler fehler(Grund grund, String detail, int element, int komponente) {
    return imKontext(
        new EdifactSyntaxFehler(
            grund, detail, gelesen(), trennzeichen, element + 2, komponente + 1),
        index + 2);
  }

  private EdifactSyntaxFehler unerwartet(String erwartet) {
    return imKontext(
        new EdifactSyntaxFehler(
            Grund.UNERWARTETES_SEGMENT, "erwartet " + erwartet, gelesen(), trennzeichen, 1, 1),
        index + 2);
  }

  private EdifactSyntaxFehler imKontext(EdifactSyntaxFehler fehler, int segmentposition) {
    return fehler
        .mitUnb(rohling.unb())
        .inNachricht(
            rohling.kopf().referenz(), rohling.unh().segment().element(1), segmentposition);
  }

  private GelesenesSegment gelesen() {
    return segmente.get(index);
  }

  private Segment segment() {
    return gelesen().segment();
  }
}
