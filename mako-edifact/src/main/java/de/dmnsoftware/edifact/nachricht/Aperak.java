package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public record Aperak(
    Nachrichtenkopf kopf,
    String dokumentenname,
    String dokumentennummer,
    Instant nachrichtendatum,
    String bezugDatenaustausch,
    Instant bezugsdatum,
    Optional<String> bezugDokument,
    Optional<String> bezugVorgang,
    MarktpartnerId absender,
    MarktpartnerId empfaenger,
    List<Anwendungsfehler> anwendungsfehler)
    implements Nachricht {

  private static final int TEXT_LAENGE = 512;

  public Aperak {
    if (!kopf.kennung().typ().equals("APERAK")) {
      throw new IllegalArgumentException("Kopf gehört nicht zu einer APERAK");
    }
    if (Stream.of(dokumentenname, dokumentennummer, bezugDatenaustausch).anyMatch(String::isEmpty)
        || bezugDokument.filter(String::isEmpty).isPresent()
        || bezugVorgang.filter(String::isEmpty).isPresent()) {
      throw new IllegalArgumentException("Leere Angabe in der APERAK");
    }
    anwendungsfehler = List.copyOf(anwendungsfehler);
  }

  public record Anwendungsfehler(
      String fehlercode,
      List<String> information,
      String nachrichtenreferenz,
      String dokumentennummer,
      Optional<String> vorgangsnummer,
      List<String> fehlerort) {

    public Anwendungsfehler {
      if (Stream.of(fehlercode, nachrichtenreferenz, dokumentennummer).anyMatch(String::isEmpty)
          || vorgangsnummer.filter(String::isEmpty).isPresent()
          || Stream.of(information, fehlerort).flatMap(List::stream).anyMatch(String::isEmpty)) {
        throw new IllegalArgumentException("Leere Angabe im Anwendungsfehler");
      }
      if (Stream.of(information, fehlerort)
          .flatMap(List::stream)
          .anyMatch(text -> text.length() > TEXT_LAENGE)) {
        throw new IllegalArgumentException("Textteil länger als " + TEXT_LAENGE + " Zeichen");
      }
      if (information.size() > 2) {
        throw new IllegalArgumentException("FTX+ABO hat höchstens zwei Textteile");
      }
      if (fehlerort.size() > 2) {
        throw new IllegalArgumentException("FTX+Z02 hat höchstens zwei Textteile");
      }
      information = List.copyOf(information);
      fehlerort = List.copyOf(fehlerort);
    }

    public Anwendungsfehler(
        String fehlercode,
        String nachrichtenreferenz,
        String dokumentennummer,
        Optional<String> vorgangsnummer,
        List<String> fehlerort) {
      this(fehlercode, List.of(), nachrichtenreferenz, dokumentennummer, vorgangsnummer, fehlerort);
    }
  }
}
