package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class AusdruckParser {

  private static final Pattern BEDINGUNG = Pattern.compile("[1-9][0-9]{0,4}");
  private static final Pattern ZEITBAUSTEIN = Pattern.compile("UB([1-9])");
  private static final Pattern PAKET =
      Pattern.compile("([1-9][0-9]{0,2})P([0-9]{1,3})\\.\\.([0-9]{1,3}|n)");
  private static final int TIEFE = 32;

  private final String text;
  private int stelle;
  private int tiefe;

  private AusdruckParser(String text) {
    this.text = text;
  }

  public static Bedingungsausdruck lies(String text) {
    var parser = new AusdruckParser(text);
    parser.leerraum();
    if (parser.amEnde()) {
      throw new Ausdrucksfehler("Leerer Ausdruck");
    }
    var ausdruck = parser.verknuepfung();
    if (!parser.amEnde()) {
      throw parser.fehler("Unerwartetes Zeichen '" + text.charAt(parser.stelle) + "'");
    }
    return ausdruck;
  }

  private Bedingungsausdruck verknuepfung() {
    List<Bedingungsausdruck> teile = new ArrayList<>();
    teile.add(folge());
    char operator = 0;
    while (!amEnde() && istOperator(text.charAt(stelle))) {
      char naechster = text.charAt(stelle);
      if (operator != 0 && naechster != operator) {
        throw fehler("Verschiedene Operatoren ohne Klammern");
      }
      operator = naechster;
      stelle++;
      leerraum();
      teile.add(folge());
    }
    return switch (operator) {
      case 0 -> teile.getFirst();
      case '∧' -> new Und(teile);
      case '∨' -> new Oder(teile);
      default -> new GenauEines(teile);
    };
  }

  private Bedingungsausdruck folge() {
    List<Bedingungsausdruck> teile = new ArrayList<>();
    teile.add(atom());
    while (!amEnde() && (text.charAt(stelle) == '[' || text.charAt(stelle) == '(')) {
      teile.add(atom());
    }
    return teile.size() == 1 ? teile.getFirst() : new Folge(teile);
  }

  private Bedingungsausdruck atom() {
    if (amEnde()) {
      throw fehler("Ausdruck endet unerwartet");
    }
    var ausdruck =
        switch (text.charAt(stelle)) {
          case '(' -> klammer();
          case '[' -> bezug();
          default -> throw fehler("Erwartet '[' oder '('");
        };
    leerraum();
    return ausdruck;
  }

  private Bedingungsausdruck klammer() {
    if (++tiefe > TIEFE) {
      throw fehler("Klammern zu tief verschachtelt");
    }
    stelle++;
    leerraum();
    var innen = verknuepfung();
    if (amEnde() || text.charAt(stelle) != ')') {
      throw fehler("Schließende Klammer fehlt");
    }
    stelle++;
    tiefe--;
    return innen;
  }

  private Bezug bezug() {
    int beginn = stelle;
    int ende = text.indexOf(']', beginn);
    if (ende < 0) {
      throw fehler("Schließende eckige Klammer fehlt");
    }
    var inhalt = text.substring(beginn + 1, ende);
    stelle = ende + 1;
    if (BEDINGUNG.matcher(inhalt).matches()) {
      return new BedingungsId(Integer.parseInt(inhalt));
    }
    var zeit = ZEITBAUSTEIN.matcher(inhalt);
    if (zeit.matches()) {
      return new Zeitbaustein(Integer.parseInt(zeit.group(1)));
    }
    var paket = PAKET.matcher(inhalt);
    if (paket.matches()) {
      int mindestens = Integer.parseInt(paket.group(2));
      int hoechstens =
          paket.group(3).equals("n") ? Paketmerkmal.UNBEGRENZT : Integer.parseInt(paket.group(3));
      if (hoechstens < mindestens) {
        throw new Ausdrucksfehler("Paketmerkmal [" + inhalt + "] mit n > m", beginn);
      }
      return new Paketmerkmal(Integer.parseInt(paket.group(1)), mindestens, hoechstens);
    }
    throw new Ausdrucksfehler("Unbekannter Bezug [" + inhalt + "]", beginn);
  }

  private void leerraum() {
    while (!amEnde() && Character.isWhitespace(text.charAt(stelle))) {
      stelle++;
    }
  }

  private boolean amEnde() {
    return stelle >= text.length();
  }

  private static boolean istOperator(char zeichen) {
    return zeichen == '∧' || zeichen == '∨' || zeichen == '⊻';
  }

  private Ausdrucksfehler fehler(String meldung) {
    return new Ausdrucksfehler(meldung, stelle);
  }
}
