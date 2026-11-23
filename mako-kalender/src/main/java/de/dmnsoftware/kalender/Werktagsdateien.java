package de.dmnsoftware.kalender;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.Year;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.regex.Pattern;

public final class Werktagsdateien {

  private static final String ORDNER = "werktage/";

  private static final String INDEX = ORDNER + "jahre.txt";

  private static final Pattern JAHR = Pattern.compile("\\d{4}");

  private Werktagsdateien() {}

  public static Werktagskalender laden() {
    return laden(Werktagsdateien.class.getClassLoader());
  }

  static Werktagskalender laden(ClassLoader loader) {
    var zeilen = text(loader, INDEX).lines().toList();
    if (zeilen.isEmpty()) {
      throw new IllegalStateException(INDEX + " nennt kein Jahr");
    }
    var jahre = new ArrayList<Kalenderjahr>();
    for (int i = 0; i < zeilen.size(); i++) {
      if (!JAHR.matcher(zeilen.get(i)).matches()) {
        throw new IllegalStateException(
            INDEX + " Zeile " + (i + 1) + ": '" + zeilen.get(i) + "' ist kein Jahr JJJJ");
      }
      var jahr = Year.parse(zeilen.get(i));
      jahre.add(lesen(jahr, text(loader, datei(jahr))));
    }
    return new Werktagskalender(jahre);
  }

  static Kalenderjahr lesen(Year jahr, String inhalt) {
    var zeilen = inhalt.lines().toList();
    var feiertage = new ArrayList<Feiertag>();
    for (int i = 0; i < zeilen.size(); i++) {
      feiertage.add(feiertag(datei(jahr) + " Zeile " + (i + 1), zeilen.get(i)));
    }
    return new Kalenderjahr(jahr, feiertage);
  }

  private static Feiertag feiertag(String stelle, String zeile) {
    var felder = zeile.split(";", 2);
    if (felder.length != 2 || felder[1].isBlank()) {
      throw new IllegalArgumentException(
          stelle + ": '" + zeile + "' ist nicht JJJJ-MM-TT;Bezeichnung");
    }
    try {
      return new Feiertag(LocalDate.parse(felder[0]), felder[1].strip());
    } catch (DateTimeParseException e) {
      throw new IllegalArgumentException(
          stelle + ": '" + felder[0] + "' ist kein Datum JJJJ-MM-TT", e);
    }
  }

  private static String datei(Year jahr) {
    return ORDNER + jahr + ".txt";
  }

  private static String text(ClassLoader loader, String pfad) {
    try (var ein = loader.getResourceAsStream(pfad)) {
      if (ein == null) {
        throw new IllegalStateException(pfad + " fehlt im Klassenpfad");
      }
      return new String(ein.readAllBytes(), UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
