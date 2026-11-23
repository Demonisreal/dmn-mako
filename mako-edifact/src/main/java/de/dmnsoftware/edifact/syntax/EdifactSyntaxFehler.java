package de.dmnsoftware.edifact.syntax;

import java.util.Optional;
import java.util.regex.Pattern;

public final class EdifactSyntaxFehler extends RuntimeException {

  private static final int AUSZUG_LAENGE = 40;
  private static final int VORLAUF = 12;
  private static final int DETAIL_LAENGE = 120;
  private static final Pattern QUALIFIER = Pattern.compile("[A-Z0-9]{1,3}");

  public enum Ebene {
    UCI,
    UCM,
    UCS,
    UCD
  }

  public enum Grund {
    UNERWARTETES_ENDE("Datei endet unerwartet", 13, 13, 13, 13),
    FREIGABE_UNGUELTIG("Freigabezeichen ohne gültiges Folgezeichen", 21, 22, 22, 22),
    UNGUELTIGES_ZEICHEN("Ungültiges Zeichen", 21, 21, 22, 21),
    UNA_UNGUELTIG("UNA-Segment ungültig", 20, 22, 22, 22),
    SEGMENTKENNUNG_UNGUELTIG("Segmentkennung ungültig", 12, 12, 15, 12),
    SEGMENT_ZU_LANG("Segment zu lang", 16, 39, 16, 39),
    ZU_VIELE_ELEMENTE("Zu viele Datenelemente", 16, 16, 16, 16),
    ZU_VIELE_KOMPONENTEN("Zu viele Gruppendatenelemente", 16, 16, 16, 16),
    DATEI_ZU_GROSS("Datei zu groß", 16, 16, 16, 16),
    NACHRICHT_ZU_GROSS("Nachricht zu groß", 16, 16, 35, 16),
    ZU_VIELE_SEGMENTE("Zu viele Segmente in der Nachricht", 16, 16, 35, 16),
    ZU_VIELE_NACHRICHTEN("Zu viele Nachrichten im Interchange", 16, 16, 16, 16),
    UNT_FEHLT("UNT fehlt", 13, 13, 13, 13),
    ZEICHENSATZ_NICHT_UNTERSTUETZT("Syntaxkennung oder -version nicht unterstützt", 2, 12, 15, 12),
    UNERWARTETES_SEGMENT("Segment an dieser Stelle nicht erlaubt", 16, 13, 15, 12),
    KEINE_NACHRICHT("Interchange ohne Nachricht", 32, 13, 13, 13),
    ZAEHLER_FALSCH("Kontrollzähler stimmt nicht", 29, 29, 16, 12),
    REFERENZ_FALSCH("Referenzen stimmen nicht überein", 28, 28, 15, 12),
    PFLICHTANGABE_FEHLT("Pflichtangabe fehlt", 13, 13, 13, 13),
    WERT_UNGUELTIG("Ungültiger Wert", 12, 12, 15, 12),
    DEZIMALZEICHEN_FALSCH("Dezimalzeichen passt nicht zum UNA", 12, 12, 15, 19);

    private final String text;
    private final int uci;
    private final int ucm;
    private final int ucs;
    private final int ucd;

    Grund(String text, int uci, int ucm, int ucs, int ucd) {
      this.text = text;
      this.uci = uci;
      this.ucm = ucm;
      this.ucs = ucs;
      this.ucd = ucd;
    }

    public String text() {
      return text;
    }

    public int contrlCode(Ebene ebene) {
      return switch (ebene) {
        case UCI -> uci;
        case UCM -> ucm;
        case UCS -> ucs;
        case UCD -> ucd;
      };
    }
  }

  private record Stelle(
      Fundstelle fundstelle,
      String tag,
      String qualifier,
      int elementposition,
      int komponentenposition) {}

  private record Bezug(
      Segment unb,
      String nachrichtenreferenz,
      Datenelement nachrichtenkennung,
      int segmentposition) {

    static final Bezug KEINER = new Bezug(null, null, null, 0);
  }

  private final Grund grund;
  private final String detail;
  private final Stelle stelle;
  private final String auszug;
  private final Bezug bezug;

  public EdifactSyntaxFehler(
      Grund grund,
      String detail,
      Fundstelle fundstelle,
      String tag,
      String qualifier,
      int elementposition,
      int komponentenposition,
      CharSequence gelesen) {
    this(
        grund,
        detail,
        new Stelle(
            fundstelle,
            Segment.gueltigeKennung(tag) ? tag : "",
            qualifier,
            elementposition,
            komponentenposition),
        fensterBis(gelesen),
        Bezug.KEINER);
  }

  public EdifactSyntaxFehler(
      Grund grund,
      String detail,
      GelesenesSegment gelesen,
      Trennzeichen trennzeichen,
      int elementposition,
      int komponentenposition) {
    this(
        grund,
        detail,
        new Stelle(
            gelesen.fundstelle(),
            gelesen.segment().tag(),
            gelesen.segment().qualifier(),
            elementposition,
            komponentenposition),
        fensterUm(gelesen.segment(), trennzeichen, elementposition),
        Bezug.KEINER);
  }

  private EdifactSyntaxFehler(
      Grund grund, String detail, Stelle stelle, String auszug, Bezug bezug) {
    super(meldung(grund, stelle));
    this.grund = grund;
    this.detail = sicher(detail, 0, DETAIL_LAENGE);
    this.stelle = stelle;
    this.auszug = auszug;
    this.bezug = bezug;
  }

  public EdifactSyntaxFehler mitUnb(Segment unb) {
    return kopie(
        new Bezug(unb, bezug.nachrichtenreferenz, bezug.nachrichtenkennung, bezug.segmentposition));
  }

  public EdifactSyntaxFehler inNachricht(
      String referenz, Datenelement nachrichtenkennung, int segmentposition) {
    return kopie(new Bezug(bezug.unb, referenz, nachrichtenkennung, segmentposition));
  }

  public Grund grund() {
    return grund;
  }

  public Ebene ebene() {
    if (bezug.nachrichtenreferenz == null) {
      return Ebene.UCI;
    }
    return switch (grund) {
      case UNA_UNGUELTIG,
          ZEICHENSATZ_NICHT_UNTERSTUETZT,
          DATEI_ZU_GROSS,
          ZU_VIELE_NACHRICHTEN,
          KEINE_NACHRICHT ->
          Ebene.UCI;
      case UNT_FEHLT -> Ebene.UCM;
      case SEGMENTKENNUNG_UNGUELTIG,
          ZU_VIELE_ELEMENTE,
          ZU_VIELE_SEGMENTE,
          NACHRICHT_ZU_GROSS,
          UNERWARTETES_SEGMENT ->
          Ebene.UCS;
      default -> ebeneNachOrt();
    };
  }

  private Ebene ebeneNachOrt() {
    if ((stelle.tag.equals("UNH") || stelle.tag.equals("UNT")) && stelle.elementposition > 0) {
      return Ebene.UCM;
    }
    return stelle.elementposition > 1 ? Ebene.UCD : Ebene.UCS;
  }

  public int contrlCode() {
    return grund.contrlCode(ebene());
  }

  public String detail() {
    return detail;
  }

  public Fundstelle fundstelle() {
    return stelle.fundstelle;
  }

  public String tag() {
    return stelle.tag;
  }

  public int elementposition() {
    return stelle.elementposition;
  }

  public int komponentenposition() {
    return stelle.komponentenposition;
  }

  public String auszug() {
    return auszug;
  }

  public Optional<Segment> unb() {
    return Optional.ofNullable(bezug.unb);
  }

  public Optional<String> nachrichtenreferenz() {
    return Optional.ofNullable(bezug.nachrichtenreferenz);
  }

  public Optional<Datenelement> nachrichtenkennung() {
    return Optional.ofNullable(bezug.nachrichtenkennung);
  }

  public int segmentposition() {
    return bezug.segmentposition;
  }

  private EdifactSyntaxFehler kopie(Bezug neu) {
    var fehler = new EdifactSyntaxFehler(grund, detail, stelle, auszug, neu);
    fehler.setStackTrace(getStackTrace());
    return fehler;
  }

  private static String meldung(Grund grund, Stelle stelle) {
    var meldung =
        new StringBuilder("Segment ")
            .append(stelle.fundstelle.segmentnummer())
            .append(", Byte ")
            .append(stelle.fundstelle.byteOffset());
    if (Segment.gueltigeKennung(stelle.tag)) {
      meldung.append(", ").append(stelle.tag);
      if (QUALIFIER.matcher(stelle.qualifier).matches()) {
        meldung.append('+').append(stelle.qualifier);
      }
    }
    if (stelle.elementposition > 0) {
      meldung.append(", Element ").append(stelle.elementposition);
    }
    if (stelle.komponentenposition > 0) {
      meldung.append(", Komponente ").append(stelle.komponentenposition);
    }
    return meldung.append(": ").append(grund.text()).toString();
  }

  private static String fensterBis(CharSequence gelesen) {
    var fenster = new StringBuilder();
    for (int i = gelesen.length() - 1; i >= 0; i--) {
      var zeichen = sicher(gelesen.charAt(i));
      if (fenster.length() + zeichen.length() > AUSZUG_LAENGE) {
        break;
      }
      fenster.insert(0, zeichen);
    }
    return fenster.toString();
  }

  private static String fensterUm(Segment segment, Trennzeichen trennzeichen, int elementposition) {
    var text = segment.alsText(trennzeichen);
    int vorElementen = Math.clamp(elementposition - 2, 0, segment.elemente().size());
    int beginn =
        vorElementen == 0
            ? 0
            : new Segment(segment.tag(), segment.elemente().subList(0, vorElementen))
                .alsText(trennzeichen)
                .length();
    return sicher(text, Math.max(0, beginn - VORLAUF), AUSZUG_LAENGE);
  }

  private static String sicher(CharSequence text, int von, int hoechstens) {
    var sicher = new StringBuilder();
    for (int i = von; i < text.length(); i++) {
      var zeichen = sicher(text.charAt(i));
      if (sicher.length() + zeichen.length() > hoechstens) {
        break;
      }
      sicher.append(zeichen);
    }
    return sicher.toString();
  }

  private static String sicher(char c) {
    if (c > 0xFF) {
      return "\\u%04X".formatted((int) c);
    }
    return Trennzeichen.istSteuerzeichen(c) ? "\\x%02X".formatted((int) c) : String.valueOf(c);
  }
}
