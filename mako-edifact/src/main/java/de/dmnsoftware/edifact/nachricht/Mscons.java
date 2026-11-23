package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.math.BigDecimal;
import java.time.Instant;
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
    messreihen = List.copyOf(messreihen);
  }

  public record Messreihe(
      Meldepunkt meldepunkt,
      Optional<Messperiode> uebertragungszeitraum,
      List<Position> positionen) {

    public Messreihe {
      positionen = List.copyOf(positionen);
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
      Messwertstatus status, BigDecimal menge, Optional<String> einheit, Messzeit zeit) {

    public Messwert {
      if (einheit.filter(String::isEmpty).isPresent()) {
        throw new IllegalArgumentException("Leere Maßeinheit");
      }
      if (menge.scale() < 0
          || menge.scale() > MENGE_LAENGE
          || menge.precision() > MENGE_LAENGE
          || menge.toPlainString().length() > MENGE_LAENGE) {
        throw new IllegalArgumentException("Menge passt nicht in n..35");
      }
    }
  }

  public sealed interface Messzeit permits Messperiode, Nutzungszeitpunkt {}

  public record Messperiode(Instant beginn, Instant ende) implements Messzeit {}

  public record Nutzungszeitpunkt(Instant zeitpunkt) implements Messzeit {}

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
}
