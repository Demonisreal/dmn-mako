package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public record Utilmd(
    Nachrichtenkopf kopf,
    String kategorie,
    String dokumentennummer,
    Instant nachrichtendatum,
    MarktpartnerId absender,
    MarktpartnerId empfaenger,
    List<Vorgang> vorgaenge)
    implements Nachricht {

  public Utilmd {
    if (!kopf.kennung().typ().equals("UTILMD")) {
      throw new IllegalArgumentException("Kopf gehört nicht zu einer UTILMD");
    }
    if (kategorie.isEmpty() || dokumentennummer.isEmpty()) {
      throw new IllegalArgumentException("BGM braucht Kategorie und Dokumentennummer");
    }
    vorgaenge = List.copyOf(vorgaenge);
  }

  public record Vorgang(
      String vorgangsnummer,
      Pruefidentifikator pruefidentifikator,
      Optional<Instant> beginn,
      Optional<Instant> ende,
      Optional<String> transaktionsgrund,
      List<Antwortstatus> antworten,
      List<MaloId> marktlokationen,
      List<MeloId> messlokationen,
      Optional<String> bezugsvorgang) {

    public Vorgang {
      if (vorgangsnummer.isEmpty()
          || transaktionsgrund.filter(String::isEmpty).isPresent()
          || bezugsvorgang.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im Vorgang");
      }
      antworten = List.copyOf(antworten);
      marktlokationen = List.copyOf(marktlokationen);
      messlokationen = List.copyOf(messlokationen);
    }
  }

  public record Antwortstatus(String code, String codeliste) {

    public Antwortstatus {
      if (code.isEmpty() || codeliste.isEmpty()) {
        throw new IllegalArgumentException("Antwortstatus braucht Code und Codeliste");
      }
    }
  }
}
