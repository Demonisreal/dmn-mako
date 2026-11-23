package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Fundstelle;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.SegmentLeser;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.InputStream;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class InterchangeLeser implements Iterator<Ereignis>, AutoCloseable {

  private static final Pattern ZAEHLER = Pattern.compile("[0-9]{1,6}");
  private static final Pattern FOLGENUMMER = Pattern.compile("[0-9]{1,2}");
  private static final DateTimeFormatter DATUM =
      DateTimeFormatter.ofPattern("uuMMdd").withResolverStyle(ResolverStyle.STRICT);
  private static final DateTimeFormatter UHRZEIT =
      DateTimeFormatter.ofPattern("HHmm").withResolverStyle(ResolverStyle.STRICT);

  private final SegmentLeser segmente;
  private final LeseGrenzen grenzen;
  private final GelesenesSegment unb;
  private final Interchangekopf kopf;
  private Nachrichtenkopf nachricht;
  private GelesenesSegment unh;
  private int segmenteInNachricht;
  private int nachrichten;
  private boolean fertig;
  private boolean defekt;

  public InterchangeLeser(InputStream eingabe) {
    this(eingabe, LeseGrenzen.STANDARD);
  }

  public InterchangeLeser(InputStream eingabe, LeseGrenzen grenzen) {
    this.segmente = new SegmentLeser(eingabe, grenzen);
    this.grenzen = grenzen;
    GelesenesSegment erstes = null;
    try {
      erstes = naechstes("UNB");
      if (!erstes.segment().tag().equals("UNB")) {
        throw fehler(Grund.UNERWARTETES_SEGMENT, "Interchange beginnt nicht mit UNB", erstes, 1, 1);
      }
      this.kopf = liesKopf(erstes);
    } catch (EdifactSyntaxFehler f) {
      segmente.close();
      throw erstes != null && erstes.segment().tag().equals("UNB") ? f.mitUnb(erstes.segment()) : f;
    } catch (RuntimeException e) {
      segmente.close();
      throw e;
    }
    this.unb = erstes;
  }

  public Interchangekopf kopf() {
    return kopf;
  }

  public GelesenesSegment unb() {
    return unb;
  }

  public Trennzeichen trennzeichen() {
    return segmente.trennzeichen();
  }

  public Fundstelle stand() {
    return segmente.stand();
  }

  @Override
  public boolean hasNext() {
    if (defekt) {
      throw new IllegalStateException("Leser ist nach einem Fehler nicht mehr nutzbar");
    }
    return !fertig;
  }

  @Override
  public Ereignis next() {
    if (!hasNext()) {
      throw new NoSuchElementException();
    }
    try {
      return nachricht == null ? zwischenNachrichten() : inNachricht();
    } catch (EdifactSyntaxFehler f) {
      defekt = true;
      throw f.mitUnb(unb.segment());
    } catch (RuntimeException e) {
      defekt = true;
      throw e;
    }
  }

  @Override
  public void close() {
    segmente.close();
  }

  private Ereignis zwischenNachrichten() {
    var gelesen = naechstes("UNZ");
    return switch (gelesen.segment().tag()) {
      case "UNH" -> {
        if (++nachrichten > grenzen.nachrichtenJeInterchange()) {
          throw fehler(
              Grund.ZU_VIELE_NACHRICHTEN,
              "höchstens " + grenzen.nachrichtenJeInterchange(),
              gelesen,
              1,
              1);
        }
        nachricht = liesNachrichtenkopf(gelesen);
        unh = gelesen;
        segmenteInNachricht = 1;
        yield new Ereignis.NachrichtBeginn(nachricht, gelesen);
      }
      case "UNZ" -> {
        pruefeUnz(gelesen);
        fertig = true;
        yield new Ereignis.InterchangeEnde(gelesen);
      }
      case "UNG", "UNE" ->
          throw fehler(
              Grund.UNERWARTETES_SEGMENT,
              "Funktionsgruppen sind in der Marktkommunikation nicht erlaubt",
              gelesen,
              1,
              1);
      default -> throw fehler(Grund.UNERWARTETES_SEGMENT, "UNH oder UNZ erwartet", gelesen, 1, 1);
    };
  }

  private Ereignis inNachricht() {
    var gelesen = naechstes("UNT");
    segmenteInNachricht++;
    if (segmenteInNachricht > grenzen.segmenteJeNachricht()) {
      throw imKontext(
          fehler(
              Grund.ZU_VIELE_SEGMENTE,
              "höchstens " + grenzen.segmenteJeNachricht(),
              gelesen,
              1,
              1));
    }
    return switch (gelesen.segment().tag()) {
      case "UNT" -> {
        pruefeUnt(gelesen);
        nachricht = null;
        unh = null;
        yield new Ereignis.NachrichtEnde(gelesen);
      }
      case "UNB", "UNZ", "UNH", "UNG", "UNE" ->
          throw imKontext(fehler(Grund.UNT_FEHLT, "", gelesen, 1, 1));
      default -> new Ereignis.Nutzsegment(gelesen, segmenteInNachricht);
    };
  }

  private GelesenesSegment naechstes(String erwartet) {
    try {
      if (!segmente.hasNext()) {
        throw erwartet.equals("UNT")
            ? new EdifactSyntaxFehler(
                Grund.UNT_FEHLT, "Datei endet", segmente.stand(), "", "", 0, 0, "")
            : new EdifactSyntaxFehler(
                Grund.UNERWARTETES_ENDE, erwartet + " fehlt", segmente.stand(), "", "", 0, 0, "");
      }
      return segmente.next();
    } catch (EdifactSyntaxFehler f) {
      if (nachricht == null) {
        throw f;
      }
      throw f.inNachricht(nachricht.referenz(), unh.segment().element(1), segmenteInNachricht + 1);
    }
  }

  private Interchangekopf liesKopf(GelesenesSegment unb) {
    var syntax = unb.segment().element(0);
    if (!syntax.komponente(0).equals("UNOC") || !syntax.komponente(1).equals("3")) {
      throw fehler(
          Grund.ZEICHENSATZ_NICHT_UNTERSTUETZT,
          "erwartet UNOC:3",
          unb,
          2,
          syntax.komponente(0).equals("UNOC") ? 2 : 1);
    }
    var absender = marktpartner(unb, 1);
    var empfaenger = marktpartner(unb, 2);
    var datum = umwandeln(unb, 3, 0, text -> LocalDate.parse(text, DATUM));
    var uhrzeit = umwandeln(unb, 3, 1, text -> LocalTime.parse(text, UHRZEIT));
    var referenz = pflicht(unb, 4, 0);
    var anwendungsreferenz = optional(unb, 6, 0);
    var testkennzeichen = unb.segment().komponente(10, 0);
    if (!testkennzeichen.isEmpty() && !testkennzeichen.equals("1")) {
      throw fehler(Grund.WERT_UNGUELTIG, "Testkennzeichen ist 1 oder leer", unb, 12, 1);
    }
    return pruefe(
        unb,
        4,
        0,
        () ->
            new Interchangekopf(
                absender,
                empfaenger,
                datum.atTime(uhrzeit).toInstant(ZoneOffset.UTC),
                referenz,
                anwendungsreferenz,
                !testkennzeichen.isEmpty()));
  }

  private MarktpartnerId marktpartner(GelesenesSegment unb, int element) {
    var id = pflicht(unb, element, 0);
    pflicht(unb, element, 1);
    var stelle = umwandeln(unb, element, 1, Vergabestelle::ausUnbCode);
    return pruefe(unb, element, 0, () -> new MarktpartnerId(id, stelle));
  }

  private Nachrichtenkopf liesNachrichtenkopf(GelesenesSegment kopfsegment) {
    try {
      var referenz = pflicht(kopfsegment, 0, 0);
      var kennung =
          new Nachrichtenkennung(
              pflicht(kopfsegment, 1, 0),
              pflicht(kopfsegment, 1, 1),
              pflicht(kopfsegment, 1, 2),
              pflicht(kopfsegment, 1, 3),
              pflicht(kopfsegment, 1, 4));
      var zuordnung = optional(kopfsegment, 2, 0);
      var uebermittlung =
          kopfsegment.segment().element(3).istLeer()
              ? Optional.<Uebermittlungsstatus>empty()
              : Optional.of(uebermittlungsstatus(kopfsegment));
      return pruefe(
          kopfsegment,
          0,
          0,
          () -> new Nachrichtenkopf(referenz, kennung, zuordnung, uebermittlung));
    } catch (EdifactSyntaxFehler f) {
      var referenz = kopfsegment.segment().komponente(0, 0);
      throw referenz.isEmpty() ? f : f.inNachricht(referenz, kopfsegment.segment().element(1), 1);
    }
  }

  private Uebermittlungsstatus uebermittlungsstatus(GelesenesSegment kopfsegment) {
    var folgenummer = pflicht(kopfsegment, 3, 0);
    if (!FOLGENUMMER.matcher(folgenummer).matches()) {
      throw fehler(Grund.WERT_UNGUELTIG, "Übermittlungsfolgenummer ist n..2", kopfsegment, 5, 1);
    }
    var ersteOderLetzte = optional(kopfsegment, 3, 1);
    return pruefe(
        kopfsegment,
        3,
        1,
        () -> new Uebermittlungsstatus(Integer.parseInt(folgenummer), ersteOderLetzte));
  }

  private void pruefeUnt(GelesenesSegment unt) {
    int gezaehlt = zaehler(unt, 0);
    if (gezaehlt != segmenteInNachricht) {
      throw imKontext(
          fehler(
              Grund.ZAEHLER_FALSCH,
              "UNT nennt " + gezaehlt + " Segmente, gezählt " + segmenteInNachricht,
              unt,
              2,
              1));
    }
    if (!pflicht(unt, 1, 0).equals(nachricht.referenz())) {
      throw imKontext(fehler(Grund.REFERENZ_FALSCH, "UNT passt nicht zum UNH", unt, 3, 1));
    }
  }

  private void pruefeUnz(GelesenesSegment unz) {
    int gezaehlt = zaehler(unz, 0);
    if (gezaehlt != nachrichten) {
      throw fehler(
          Grund.ZAEHLER_FALSCH,
          "UNZ nennt " + gezaehlt + " Nachrichten, gezählt " + nachrichten,
          unz,
          2,
          1);
    }
    if (!pflicht(unz, 1, 0).equals(kopf.referenz())) {
      throw fehler(Grund.REFERENZ_FALSCH, "UNZ passt nicht zum UNB", unz, 3, 1);
    }
    if (nachrichten == 0) {
      throw fehler(Grund.KEINE_NACHRICHT, "", unz, 1, 1);
    }
    if (segmente.hasNext()) {
      throw fehler(Grund.UNERWARTETES_SEGMENT, "Daten nach UNZ", segmente.next(), 1, 1);
    }
  }

  private int zaehler(GelesenesSegment gelesen, int element) {
    var text = pflicht(gelesen, element, 0);
    if (!ZAEHLER.matcher(text).matches()) {
      throw imKontext(fehler(Grund.WERT_UNGUELTIG, "Zähler ist n..6", gelesen, element + 2, 1));
    }
    return Integer.parseInt(text);
  }

  private String pflicht(GelesenesSegment gelesen, int element, int komponente) {
    var text = gelesen.segment().komponente(element, komponente);
    if (text.isEmpty()) {
      throw imKontext(fehler(Grund.PFLICHTANGABE_FEHLT, "", gelesen, element + 2, komponente + 1));
    }
    return text;
  }

  private Optional<String> optional(GelesenesSegment gelesen, int element, int komponente) {
    return Optional.of(gelesen.segment().komponente(element, komponente))
        .filter(text -> !text.isEmpty());
  }

  private <T> T umwandeln(
      GelesenesSegment gelesen, int element, int komponente, Function<String, T> umwandlung) {
    var text = gelesen.segment().komponente(element, komponente);
    return pruefe(gelesen, element, komponente, () -> umwandlung.apply(text));
  }

  private <T> T pruefe(
      GelesenesSegment gelesen, int element, int komponente, Supplier<T> erzeugung) {
    try {
      return erzeugung.get();
    } catch (IllegalArgumentException e) {
      throw imKontext(
          fehler(Grund.WERT_UNGUELTIG, e.getMessage(), gelesen, element + 2, komponente + 1));
    } catch (DateTimeException e) {
      throw imKontext(
          fehler(
              Grund.WERT_UNGUELTIG,
              "kein gültiges Datum oder keine gültige Uhrzeit",
              gelesen,
              element + 2,
              komponente + 1));
    }
  }

  private EdifactSyntaxFehler imKontext(EdifactSyntaxFehler fehler) {
    return nachricht == null
        ? fehler
        : fehler.inNachricht(nachricht.referenz(), unh.segment().element(1), segmenteInNachricht);
  }

  private EdifactSyntaxFehler fehler(
      Grund grund,
      String detail,
      GelesenesSegment gelesen,
      int elementposition,
      int komponentenposition) {
    return new EdifactSyntaxFehler(
        grund, detail, gelesen, segmente.trennzeichen(), elementposition, komponentenposition);
  }
}
