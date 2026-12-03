package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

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
      Optional<LocalDate> uebertragungstagAnmeldung,
      Optional<Instant> lieferbeginnInBearbeitung,
      Optional<Instant> naechsteBearbeitung,
      Optional<Transaktionsgrund> transaktionsgrund,
      List<Antwortstatus> antworten,
      Optional<Antwortstatus> antwortDesDritten,
      List<MaloId> marktlokationen,
      List<MeloId> messlokationen,
      Optional<String> bezugsvorgang,
      List<Sequenz> sequenzen,
      List<Beteiligter> beteiligte) {

    public Vorgang {
      if (vorgangsnummer.isEmpty() || bezugsvorgang.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im Vorgang");
      }
      antworten = List.copyOf(antworten);
      marktlokationen = List.copyOf(marktlokationen);
      messlokationen = List.copyOf(messlokationen);
      sequenzen = List.copyOf(sequenzen);
      beteiligte = List.copyOf(beteiligte);
    }
  }

  public record Transaktionsgrund(String grund, Optional<String> ergaenzung) {

    public Transaktionsgrund {
      if (grund.isEmpty() || ergaenzung.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leerer Transaktionsgrund");
      }
    }
  }

  public record Antwortstatus(String code, String codeliste) {

    public Antwortstatus {
      if (code.isEmpty() || codeliste.isEmpty()) {
        throw new IllegalArgumentException("Antwortstatus braucht Code und Codeliste");
      }
    }
  }

  public record Sequenz(
      String handlung,
      Optional<String> folgenummer,
      Optional<Produkt> produkt,
      List<Merkmal> merkmale) {

    public Sequenz {
      if (handlung.isEmpty() || folgenummer.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im SEQ");
      }
      merkmale = List.copyOf(merkmale);
    }
  }

  public record Produkt(String code, String art) {

    public Produkt {
      if (code.isEmpty() || art.isEmpty()) {
        throw new IllegalArgumentException("Produkt braucht Code und Art");
      }
    }
  }

  public record Merkmal(
      Optional<String> klasse,
      Optional<String> merkmal,
      Optional<String> auspraegung,
      List<Merkmalswert> werte) {

    public Merkmal {
      if (klasse.isEmpty() && merkmal.isEmpty()) {
        throw new IllegalArgumentException("CCI braucht Klasse oder Merkmal");
      }
      if (Stream.of(klasse, merkmal, auspraegung)
          .anyMatch(teil -> teil.filter(String::isEmpty).isPresent())) {
        throw new IllegalArgumentException("Leere Angabe im CCI");
      }
      werte = List.copyOf(werte);
    }
  }

  public record Merkmalswert(String code, Optional<String> codeliste, Optional<String> wert) {

    public Merkmalswert {
      if (code.isEmpty()
          || codeliste.filter(String::isEmpty).isPresent()
          || wert.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe im CAV");
      }
    }
  }

  public sealed interface Beteiligter {

    String rolle();

    record Marktpartner(String rolle, MarktpartnerId id) implements Beteiligter {

      public Marktpartner {
        if (rolle.isEmpty()) {
          throw new IllegalArgumentException("Beteiligter ohne Rolle");
        }
      }
    }

    record Kunde(String rolle, Name name, Optional<Anschrift> anschrift) implements Beteiligter {

      public Kunde {
        if (rolle.isEmpty()) {
          throw new IllegalArgumentException("Beteiligter ohne Rolle");
        }
      }
    }
  }

  public record Name(List<String> teile, String struktur) {

    public Name {
      teile = ohneLeeresEnde(teile);
      if (teile.isEmpty() || teile.size() > 5 || teile.getFirst().isEmpty() || struktur.isEmpty()) {
        throw new IllegalArgumentException("Name braucht ein bis fünf Teile und eine Struktur");
      }
    }
  }

  public record Anschrift(
      List<String> strasse, String ort, Optional<String> postleitzahl, String land) {

    public Anschrift {
      strasse = ohneLeeresEnde(strasse);
      if (strasse.isEmpty() || strasse.size() > 4 || strasse.getFirst().isEmpty()) {
        throw new IllegalArgumentException("Straße braucht ein bis vier Teile");
      }
      if (ort.isEmpty() || land.isEmpty() || postleitzahl.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Angabe in der Anschrift");
      }
    }
  }

  private static List<String> ohneLeeresEnde(List<String> teile) {
    int ende = teile.size();
    while (ende > 0 && teile.get(ende - 1).isEmpty()) {
      ende--;
    }
    return List.copyOf(teile.subList(0, ende));
  }
}
