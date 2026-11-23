package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Fehlerort;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class Aperakbau {

  public record Bezug(
      MarktpartnerId wir,
      MarktpartnerId partner,
      String datenaustauschreferenz,
      Instant uebertragungsdatum,
      Instant erstellt,
      String nummern) {}

  public record Fehler(
      String nachrichtenreferenz,
      String dokumentennummer,
      Optional<String> vorgangsnummer,
      ErcZuordnung.Fehlercode code,
      Fehlerort ort,
      List<String> information) {

    public Fehler {
      information = List.copyOf(information);
    }
  }

  public record Anerkennung(
      String nachrichtenreferenz, String dokumentennummer, Optional<String> vorgangsnummer) {}

  private final Nachrichtenkennung kennung;

  public Aperakbau(Nachrichtenkennung kennung) {
    this.kennung = kennung;
  }

  public Optional<Aperak> fehlermeldung(Bezug bezug, List<Fehler> fehler) {
    if (fehler.isEmpty()) {
      return Optional.empty();
    }
    var anwendungsfehler =
        fehler.stream()
            .map(eintrag -> {
              var code = eintrag.code();
              return new Aperak.Anwendungsfehler(
                  code.erc(),
                  eintrag.information(),
                  eintrag.nachrichtenreferenz(),
                  eintrag.dokumentennummer(),
                  eintrag.vorgangsnummer(),
                  code.mitOrt() ? eintrag.ort().teile() : List.of());
            })
            .toList();
    return Optional.of(
        aperak(bezug, 1, "313", Optional.empty(), Optional.empty(), anwendungsfehler));
  }

  public List<Aperak> anerkennungen(Bezug bezug, List<Anerkennung> anerkennungen) {
    List<Aperak> aperaks = new ArrayList<>();
    int nummer = 1;
    for (var anerkennung : anerkennungen) {
      aperaks.add(
          aperak(
              bezug,
              nummer++,
              "312",
              Optional.of(anerkennung.dokumentennummer()),
              anerkennung.vorgangsnummer(),
              List.of()));
    }
    return aperaks;
  }

  private Aperak aperak(
      Bezug bezug,
      int nummer,
      String dokumentenname,
      Optional<String> dokument,
      Optional<String> vorgang,
      List<Aperak.Anwendungsfehler> fehler) {
    return new Aperak(
        new Nachrichtenkopf(Integer.toString(nummer), kennung),
        dokumentenname,
        bezug.nummern() + nummer,
        bezug.erstellt().truncatedTo(ChronoUnit.MINUTES),
        bezug.datenaustauschreferenz(),
        bezug.uebertragungsdatum(),
        dokument,
        vorgang,
        bezug.wir(),
        bezug.partner(),
        fehler);
  }
}
