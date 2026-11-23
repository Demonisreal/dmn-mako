package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class Messwertnachrichten {

  public static final String OBIS_HOCHTARIF = "1-1:1.8.1";
  public static final String OBIS_NIEDERTARIF = "1-1:1.8.2";
  public static final String OBIS_BEZUG = "1-1:1.29.0";
  public static final String OBIS_EINSPEISUNG = "1-1:2.29.0";
  public static final String OBIS_ENERGIEMENGE = "1-1:1.8.0";

  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  private final Testkennungen kennungen;
  private final Instant jetzt;
  private int laufnummer;

  public Messwertnachrichten(Testkennungen kennungen, Instant jetzt) {
    this.kennungen = kennungen;
    this.jetzt = jetzt.truncatedTo(ChronoUnit.MINUTES);
  }

  public Messwertnachrichten um(Instant zeitpunkt) {
    return new Messwertnachrichten(kennungen, zeitpunkt);
  }

  public Mscons zaehlerstaende(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MeloId melo,
      String geraetenummer,
      Instant nutzungszeitpunkt,
      LocalDate ablesedatum,
      BigDecimal hochtarif,
      BigDecimal niedertarif) {
    var reihe =
        new Mscons.Messreihe(
            Optional.of(melo),
            Optional.empty(),
            Optional.of(geraetenummer),
            Optional.empty(),
            List.of(
                stand(1, OBIS_HOCHTARIF, nutzungszeitpunkt, ablesedatum, hochtarif),
                stand(2, OBIS_NIEDERTARIF, nutzungszeitpunkt, ablesedatum, niedertarif)));
    return mscons("7", 13017, messstellenbetreiber, lieferant, reihe);
  }

  public Mscons lastgangMesslokation(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MeloId melo,
      Instant beginn,
      List<BigDecimal> bezug,
      List<BigDecimal> einspeisung) {
    var positionen =
        List.of(
            new Mscons.Position(1, OBIS_BEZUG, "SRW", wahreWerte(beginn, bezug)),
            new Mscons.Position(2, OBIS_EINSPEISUNG, "SRW", wahreWerte(beginn, einspeisung)));
    return mscons("7", 13018, messstellenbetreiber, lieferant, lastgang(melo, positionen));
  }

  public Mscons lastgangMarktlokation(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MaloId malo,
      Instant beginn,
      List<BigDecimal> werte) {
    return lastgangMarktlokation(messstellenbetreiber, lieferant, malo, wahreWerte(beginn, werte));
  }

  public Mscons lastgangMarktlokation(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MaloId malo,
      List<Mscons.Messwert> werte) {
    var position = new Mscons.Position(1, OBIS_BEZUG, "SRW", werte);
    return mscons("Z48", 13025, messstellenbetreiber, lieferant, lastgang(malo, List.of(position)));
  }

  public Mscons energiemenge(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MaloId malo,
      String konfigurationsId,
      Instant beginn,
      Instant ende,
      BigDecimal menge) {
    var reihe =
        new Mscons.Messreihe(
            Optional.of(malo),
            Optional.empty(),
            Optional.empty(),
            Optional.of(konfigurationsId),
            List.of(
                new Mscons.Position(
                    1,
                    OBIS_ENERGIEMENGE,
                    "SRW",
                    List.of(
                        new Mscons.Messwert(
                            Mscons.Messwertstatus.WAHRER_WERT,
                            menge,
                            Optional.of("KWH"),
                            new Mscons.Messperiode(beginn, ende))))));
    return mscons("7", 13019, messstellenbetreiber, lieferant, reihe);
  }

  public Mscons storno(Mscons original) {
    var reihe =
        new Mscons.Messreihe(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), List.of());
    return new Mscons(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.MSCONS),
        original.dokumentenname(),
        kennungen.referenz(),
        "1",
        jetzt,
        new Pruefidentifikator(13006),
        Optional.of(original.dokumentennummer()),
        Optional.empty(),
        original.absender(),
        original.empfaenger(),
        List.of(reihe));
  }

  public Mscons.Messwert viertelstunde(Instant beginn, BigDecimal menge) {
    return viertelstunde(beginn, menge, Mscons.Messwertstatus.WAHRER_WERT, List.of());
  }

  public Mscons.Messwert vorlaeufig(Instant beginn, BigDecimal menge) {
    return viertelstunde(beginn, menge, Mscons.Messwertstatus.VORLAEUFIGER_WERT, List.of());
  }

  public Mscons.Messwert ersatzwert(Instant beginn, BigDecimal menge) {
    return viertelstunde(
        beginn,
        menge,
        Mscons.Messwertstatus.ERSATZWERT,
        List.of(statusangabe("Z32", "Z88"), statusangabe("Z40", "Z74")));
  }

  public Mscons.Messwert korrigiert(Instant beginn, BigDecimal menge, String korrekturgrund) {
    return viertelstunde(
        beginn,
        menge,
        Mscons.Messwertstatus.WAHRER_WERT,
        List.of(statusangabe("Z34", korrekturgrund)));
  }

  private Mscons.Messwert viertelstunde(
      Instant beginn,
      BigDecimal menge,
      Mscons.Messwertstatus status,
      List<Mscons.Statusangabe> statusangaben) {
    return new Mscons.Messwert(
        status,
        menge,
        Optional.of("KWH"),
        new Mscons.Messperiode(beginn, beginn.plus(VIERTELSTUNDE)),
        Optional.empty(),
        Optional.empty(),
        statusangaben);
  }

  private List<Mscons.Messwert> wahreWerte(Instant beginn, List<BigDecimal> mengen) {
    var werte = new ArrayList<Mscons.Messwert>();
    for (int i = 0; i < mengen.size(); i++) {
      werte.add(viertelstunde(beginn.plus(VIERTELSTUNDE.multipliedBy(i)), mengen.get(i)));
    }
    return werte;
  }

  private static Mscons.Position stand(
      int positionsnummer,
      String obis,
      Instant nutzungszeitpunkt,
      LocalDate ablesedatum,
      BigDecimal stand) {
    return new Mscons.Position(
        positionsnummer,
        obis,
        "SRW",
        List.of(
            new Mscons.Messwert(
                Mscons.Messwertstatus.WAHRER_WERT,
                stand,
                Optional.of("KWH"),
                new Mscons.Nutzungszeitpunkt(nutzungszeitpunkt),
                Optional.of(new Mscons.Ablesedatum(ablesedatum)),
                Optional.empty(),
                List.of())));
  }

  private static Mscons.Messreihe lastgang(
      Meldepunkt meldepunkt, List<Mscons.Position> positionen) {
    var perioden =
        positionen.stream()
            .flatMap(position -> position.werte().stream())
            .map(Mscons.Messwert::zeit)
            .<Mscons.Messperiode>mapMulti((zeit, ziel) -> {
              if (zeit instanceof Mscons.Messperiode periode) {
                ziel.accept(periode);
              }
            })
            .toList();
    var zeitraum =
        new Mscons.Messperiode(
            perioden.stream().map(Mscons.Messperiode::beginn).min(Instant::compareTo).orElseThrow(),
            perioden.stream().map(Mscons.Messperiode::ende).max(Instant::compareTo).orElseThrow());
    return new Mscons.Messreihe(meldepunkt, Optional.of(zeitraum), positionen);
  }

  private static Mscons.Statusangabe statusangabe(String kategorie, String anlass) {
    return new Mscons.Statusangabe(kategorie, Optional.empty(), Optional.of(anlass));
  }

  private Mscons mscons(
      String dokumentenname,
      int pruefidentifikator,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Mscons.Messreihe reihe) {
    return new Mscons(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.MSCONS),
        dokumentenname,
        kennungen.referenz(),
        "9",
        jetzt,
        new Pruefidentifikator(pruefidentifikator),
        absender,
        empfaenger,
        List.of(reihe));
  }

  private String naechste(String praefix) {
    return praefix + ++laufnummer;
  }
}
