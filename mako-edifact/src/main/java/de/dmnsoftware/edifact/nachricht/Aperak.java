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
      String nachrichtenreferenz,
      String dokumentennummer,
      Optional<String> vorgangsnummer,
      List<String> fehlerort) {

    public Anwendungsfehler {
      if (Stream.of(fehlercode, nachrichtenreferenz, dokumentennummer).anyMatch(String::isEmpty)
          || vorgangsnummer.filter(String::isEmpty).isPresent()
          || fehlerort.stream().anyMatch(String::isEmpty)) {
        throw new IllegalArgumentException("Leere Angabe im Anwendungsfehler");
      }
      if (fehlerort.size() > 5) {
        throw new IllegalArgumentException("FTX+Z02 hat höchstens fünf Textteile");
      }
      fehlerort = List.copyOf(fehlerort);
    }
  }
}
