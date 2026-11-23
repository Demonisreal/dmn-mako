package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public record Mscons(
    Nachrichtenkopf kopf,
    String dokumentenname,
    String dokumentennummer,
    String nachrichtenfunktion,
    Instant nachrichtendatum,
    Pruefidentifikator pruefidentifikator,
    Optional<String> stornoreferenz,
    Optional<String> anforderungsreferenz,
    MarktpartnerId absender,
    MarktpartnerId empfaenger,
    List<Messreihe> messreihen)
    implements Nachricht {

  private static final int MENGE_LAENGE = 35;

  public Mscons {
    if (!kopf.kennung().typ().equals("MSCONS")) {
      throw new IllegalArgumentException("Kopf gehört nicht zu einer MSCONS");
    }
    if (dokumentenname.isEmpty() || dokumentennummer.isEmpty() || nachrichtenfunktion.isEmpty()) {
      throw new IllegalArgumentException("BGM ist unvollständig");
    }
    nichtLeer(stornoreferenz, "Leere Referenz RFF+ACW");
    nichtLeer(anforderungsreferenz, "Leere Referenz RFF+AGI");
    messreihen = List.copyOf(messreihen);
  }

  public Mscons(
      Nachrichtenkopf kopf,
      String dokumentenname,
      String dokumentennummer,
      String nachrichtenfunktion,
      Instant nachrichtendatum,
      Pruefidentifikator pruefidentifikator,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      List<Messreihe> messreihen) {
    this(
        kopf,
        dokumentenname,
        dokumentennummer,
        nachrichtenfunktion,
        nachrichtendatum,
        pruefidentifikator,
        Optional.empty(),
        Optional.empty(),
        absender,
        empfaenger,
        messreihen);
  }

  public record Messreihe(
      Optional<Meldepunkt> meldepunkt,
      Optional<Messperiode> uebertragungszeitraum,
      Optional<String> geraetenummer,
      Optional<String> konfigurationsId,
      List<Position> positionen) {

    public Messreihe {
      nichtLeer(geraetenummer, "Leere Gerätenummer");
      nichtLeer(konfigurationsId, "Leere Konfigurations-ID");
      positionen = List.copyOf(positionen);
    }

    public Messreihe(
        Meldepunkt meldepunkt,
        Optional<Messperiode> uebertragungszeitraum,
        List<Position> positionen) {
      this(
          Optional.of(meldepunkt),
          uebertragungszeitraum,
          Optional.empty(),
          Optional.empty(),
          positionen);
    }
  }

  public record Position(
      int positionsnummer, String kennzahl, String kennzahlart, List<Messwert> werte) {

    public Position {
      if (positionsnummer < 0 || positionsnummer > 999_999) {
        throw new IllegalArgumentException("Positionsnummer ist nicht n..6");
      }
      if (kennzahl.isEmpty() || kennzahlart.isEmpty()) {
        throw new IllegalArgumentException("PIA braucht Kennzahl und Art");
      }
      werte = List.copyOf(werte);
    }
  }

  public record Messwert(
      Messwertstatus status,
      BigDecimal menge,
      Optional<String> einheit,
      Messzeit zeit,
      Optional<Ablesung> ablesung,
      Optional<Instant> aenderungszeitpunkt,
      List<Statusangabe> statusangaben) {

    public Messwert {
      nichtLeer(einheit, "Leere Maßeinheit");
      if (menge.scale() < 0
          || menge.scale() > MENGE_LAENGE
          || menge.precision() > MENGE_LAENGE
          || menge.toPlainString().length() > MENGE_LAENGE) {
        throw new IllegalArgumentException("Menge passt nicht in n..35");
      }
      statusangaben = List.copyOf(statusangaben);
    }

    public Messwert(
        Messwertstatus status, BigDecimal menge, Optional<String> einheit, Messzeit zeit) {
      this(status, menge, einheit, zeit, Optional.empty(), Optional.empty(), List.of());
    }
  }

  public sealed interface Messzeit permits Messperiode, Nutzungszeitpunkt {}

  public record Messperiode(Instant beginn, Instant ende) implements Messzeit {}

  public record Nutzungszeitpunkt(Instant zeitpunkt) implements Messzeit {}

  public sealed interface Ablesung permits Ablesedatum, Ablesezeitpunkt {}

  public record Ablesedatum(LocalDate datum) implements Ablesung {}

  public record Ablesezeitpunkt(Instant zeitpunkt) implements Ablesung {}

  public record Statusangabe(String kategorie, Optional<String> status, Optional<String> anlass) {

    public Statusangabe {
      if (kategorie.isEmpty()) {
        throw new IllegalArgumentException("STS ohne Statuskategorie");
      }
      nichtLeer(status, "Leerer Status in STS");
      nichtLeer(anlass, "Leerer Statusanlass in STS");
    }
  }

  public enum Messwertstatus {
    WAHRER_WERT("220"),
    ERSATZWERT("67"),
    VORSCHLAGSWERT("201"),
    NICHT_VERWENDBARER_WERT("20"),
    PROGNOSEWERT("187"),
    SUMMENWERT("79"),
    VORLAEUFIGER_WERT("Z18"),
    FEHLENDER_WERT("Z30"),
    LIEFERSCHEINWERT("Z31"),
    GRUNDLAGE_POG("Z47");

    private final String code;

    Messwertstatus(String code) {
      this.code = code;
    }

    public String code() {
      return code;
    }

    public static Messwertstatus ausCode(String code) {
      return Arrays.stream(values())
          .filter(status -> status.code.equals(code))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unbekannter Mengenqualifier"));
    }
  }

  private static void nichtLeer(Optional<String> angabe, String meldung) {
    if (angabe.filter(String::isEmpty).isPresent()) {
      throw new IllegalArgumentException(meldung);
    }
  }
}
