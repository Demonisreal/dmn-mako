package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.regex.Pattern;

public record Interchangekopf(
    MarktpartnerId absender,
    MarktpartnerId empfaenger,
    Instant erstellt,
    String referenz,
    Optional<String> anwendungsreferenz,
    boolean test) {

  private static final DateTimeFormatter DATUM =
      DateTimeFormatter.ofPattern("uuMMdd").withZone(ZoneOffset.UTC);
  private static final DateTimeFormatter UHRZEIT =
      DateTimeFormatter.ofPattern("HHmm").withZone(ZoneOffset.UTC);
  private static final Pattern REFERENZ = Pattern.compile("[A-Z0-9ÄÖÜ|{}!~-]{1,14}");
  private static final Instant FRUEHESTENS = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant SPAETESTENS = Instant.parse("2100-01-01T00:00:00Z");

  public Interchangekopf {
    pruefe(erstellt, referenz, anwendungsreferenz);
  }

  public Segment alsUnb() {
    return unb(
        Datenelement.of(absender.id(), absender.vergabestelle().unbCode()),
        Datenelement.of(empfaenger.id(), empfaenger.vergabestelle().unbCode()),
        erstellt,
        referenz,
        anwendungsreferenz,
        test);
  }

  public static Segment unb(
      Datenelement absender,
      Datenelement empfaenger,
      Instant erstellt,
      String referenz,
      Optional<String> anwendungsreferenz,
      boolean test) {
    pruefe(erstellt, referenz, anwendungsreferenz);
    if (absender.istLeer() || empfaenger.istLeer()) {
      throw new IllegalArgumentException("UNB braucht Absender und Empfänger");
    }
    return new Segment(
            "UNB",
            Datenelement.of("UNOC", "3"),
            absender,
            empfaenger,
            Datenelement.of(DATUM.format(erstellt), UHRZEIT.format(erstellt)),
            Datenelement.of(referenz),
            Datenelement.LEER,
            Datenelement.of(anwendungsreferenz.orElse("")),
            Datenelement.LEER,
            Datenelement.LEER,
            Datenelement.LEER,
            Datenelement.of(test ? "1" : ""))
        .gekuerzt();
  }

  private static void pruefe(
      Instant erstellt, String referenz, Optional<String> anwendungsreferenz) {
    if (!REFERENZ.matcher(referenz).matches()) {
      throw new IllegalArgumentException(
          "Datenaustauschreferenz verletzt die Zeichenregel der Allgemeinen Festlegungen");
    }
    if (erstellt.isBefore(FRUEHESTENS)
        || !erstellt.isBefore(SPAETESTENS)
        || !erstellt.truncatedTo(ChronoUnit.MINUTES).equals(erstellt)) {
      throw new IllegalArgumentException("Erstellzeit passt nicht in JJMMTT:HHMM");
    }
    if (anwendungsreferenz.filter(String::isEmpty).isPresent()) {
      throw new IllegalArgumentException("Leere Anwendungsreferenz");
    }
  }
}
