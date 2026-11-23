package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public final class Testnachrichten {

  public static final String OBIS_LASTGANG = "1-1:1.29.0";
  public static final String OBIS_ZAEHLERSTAND = "1-1:1.8.0";

  public static final String PRODUKT_BILANZKREIS = "9991000002082";
  public static final String BILANZKREIS = "11YMUSTER-BK-0001";
  public static final Utilmd.Name KUNDE = new Utilmd.Name(List.of("Beispiel", "Erika"), "Z01");
  public static final Utilmd.Anschrift ANSCHRIFT =
      new Utilmd.Anschrift(
          List.of("Musterweg", "", "12"), "Musterstadt", Optional.of("01234"), "DE");

  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  private final Instant jetzt;
  private int laufnummer;

  public Testnachrichten(Instant jetzt) {
    this.jetzt = jetzt;
  }

  public Utilmd anmeldung(
      MarktpartnerId lieferant, MarktpartnerId netzbetreiber, MaloId malo, Instant lieferbeginn) {
    return utilmd(
        "E01",
        lieferant,
        netzbetreiber,
        new Utilmd.Vorgang(
            naechste("V"),
            new Pruefidentifikator(55001),
            Optional.of(lieferbeginn),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new Utilmd.Transaktionsgrund("E03", Optional.of("ZW4"))),
            List.of(),
            Optional.empty(),
            List.of(malo),
            List.of(),
            Optional.empty(),
            List.of(
                new Utilmd.Sequenz(
                    "Z79",
                    Optional.of("1"),
                    Optional.of(new Utilmd.Produkt(PRODUKT_BILANZKREIS, "Z11")),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z66"),
                            Optional.empty(),
                            Optional.empty(),
                            List.of(
                                new Utilmd.Merkmalswert(
                                    "ZV4", Optional.empty(), Optional.of(BILANZKREIS)))))),
                new Utilmd.Sequenz(
                    "ZH0",
                    Optional.of("1"),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z65"), Optional.empty(), Optional.of("Z01"), List.of()))),
                new Utilmd.Sequenz(
                    "Z01",
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.empty(), Optional.of("Z15"), Optional.empty(), List.of()))),
                new Utilmd.Sequenz(
                    "Z75",
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z61"), Optional.of("ZG0"), Optional.empty(), List.of())))),
            List.of(
                new Utilmd.Beteiligter.Kunde("Z09", KUNDE, Optional.empty()),
                new Utilmd.Beteiligter.Kunde("Z04", KUNDE, Optional.of(ANSCHRIFT)))));
  }

  public Utilmd abmeldung(
      MarktpartnerId lieferant,
      MarktpartnerId netzbetreiber,
      MaloId malo,
      Instant lieferende,
      String transaktionsgrund) {
    return utilmd(
        "E02",
        lieferant,
        netzbetreiber,
        new Utilmd.Vorgang(
            naechste("V"),
            new Pruefidentifikator(55004),
            Optional.empty(),
            Optional.of(lieferende),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new Utilmd.Transaktionsgrund(transaktionsgrund, Optional.empty())),
            List.of(),
            Optional.empty(),
            List.of(malo),
            List.of(),
            Optional.empty(),
            List.of(),
            List.of()));
  }

  public Utilmd antwort(
      Utilmd anfrage, Pruefidentifikator pruefidentifikator, Utilmd.Antwortstatus status) {
    var vorgaenge =
        anfrage.vorgaenge().stream()
            .map(vorgang ->
                new Utilmd.Vorgang(
                    naechste("A"),
                    pruefidentifikator,
                    vorgang.beginn(),
                    vorgang.ende(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(status),
                    Optional.empty(),
                    vorgang.marktlokationen(),
                    vorgang.messlokationen(),
                    Optional.of(vorgang.vorgangsnummer()),
                    List.of(),
                    List.of()))
            .toList();
    return new Utilmd(
        kopf(Nachrichtenkennung.UTILMD),
        anfrage.kategorie(),
        naechste("D"),
        jetzt,
        anfrage.empfaenger(),
        anfrage.absender(),
        vorgaenge);
  }

  public Mscons lastgang(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MaloId malo,
      Instant beginn,
      List<BigDecimal> viertelstundenwerte) {
    var werte = new ArrayList<Mscons.Messwert>();
    for (int i = 0; i < viertelstundenwerte.size(); i++) {
      werte.add(
          viertelstunde(
              beginn.plus(VIERTELSTUNDE.multipliedBy(i)),
              viertelstundenwerte.get(i),
              Mscons.Messwertstatus.WAHRER_WERT));
    }
    return lastgang(messstellenbetreiber, lieferant, malo, werte);
  }

  public Mscons lastgang(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MaloId malo,
      List<Mscons.Messwert> werte) {
    var perioden =
        werte.stream()
            .map(Mscons.Messwert::zeit)
            .<Mscons.Messperiode>mapMulti((zeit, ziel) -> {
              if (zeit instanceof Mscons.Messperiode periode) {
                ziel.accept(periode);
              }
            })
            .toList();
    var zeitraum =
        perioden.isEmpty()
            ? Optional.<Mscons.Messperiode>empty()
            : Optional.of(
                new Mscons.Messperiode(
                    perioden.stream()
                        .map(Mscons.Messperiode::beginn)
                        .min(Instant::compareTo)
                        .orElseThrow(),
                    perioden.stream()
                        .map(Mscons.Messperiode::ende)
                        .max(Instant::compareTo)
                        .orElseThrow()));
    var reihe =
        new Mscons.Messreihe(
            malo, zeitraum, List.of(new Mscons.Position(1, OBIS_LASTGANG, "SRW", werte)));
    return mscons("Z48", 13025, messstellenbetreiber, lieferant, reihe);
  }

  public Mscons.Messwert viertelstunde(
      Instant beginn, BigDecimal menge, Mscons.Messwertstatus status) {
    return new Mscons.Messwert(
        status,
        menge,
        Optional.of("KWH"),
        new Mscons.Messperiode(beginn, beginn.plus(VIERTELSTUNDE)));
  }

  public Mscons zaehlerstand(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MeloId melo,
      Instant nutzungszeitpunkt,
      BigDecimal stand) {
    var reihe =
        new Mscons.Messreihe(
            melo,
            Optional.empty(),
            List.of(
                new Mscons.Position(
                    1,
                    OBIS_ZAEHLERSTAND,
                    "SRW",
                    List.of(
                        new Mscons.Messwert(
                            Mscons.Messwertstatus.WAHRER_WERT,
                            stand,
                            Optional.empty(),
                            new Mscons.Nutzungszeitpunkt(nutzungszeitpunkt))))));
    return mscons("7", 13017, messstellenbetreiber, lieferant, reihe);
  }

  public Aperak fehlermeldung(
      Nachricht bezug,
      String datenaustauschreferenz,
      Instant empfangen,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      String fehlercode) {
    return new Aperak(
        kopf(Nachrichtenkennung.APERAK),
        "313",
        naechste("D"),
        jetzt,
        datenaustauschreferenz,
        empfangen,
        Optional.empty(),
        Optional.empty(),
        absender,
        empfaenger,
        List.of(
            new Aperak.Anwendungsfehler(
                fehlercode,
                bezug.kopf().referenz(),
                dokumentennummer(bezug),
                Optional.empty(),
                List.of())));
  }

  public Contrl bestaetigung(
      String datenaustauschreferenz, MarktpartnerId absender, MarktpartnerId empfaenger) {
    return new Contrl(
        kopf(Nachrichtenkennung.CONTRL),
        new Contrl.Uebertragungsdateiantwort(
            datenaustauschreferenz,
            Contrl.Partnerangabe.aus(absender),
            Contrl.Partnerangabe.aus(empfaenger),
            Contrl.Aktion.BESTAETIGT,
            OptionalInt.empty(),
            Optional.empty(),
            Optional.empty()),
        List.of());
  }

  private Utilmd utilmd(
      String kategorie,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Utilmd.Vorgang vorgang) {
    return new Utilmd(
        kopf(Nachrichtenkennung.UTILMD),
        kategorie,
        naechste("D"),
        jetzt,
        absender,
        empfaenger,
        List.of(vorgang));
  }

  private Mscons mscons(
      String dokumentenname,
      int pruefidentifikator,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Mscons.Messreihe reihe) {
    return new Mscons(
        kopf(Nachrichtenkennung.MSCONS),
        dokumentenname,
        naechste("D"),
        "9",
        jetzt,
        new Pruefidentifikator(pruefidentifikator),
        absender,
        empfaenger,
        List.of(reihe));
  }

  private Nachrichtenkopf kopf(Nachrichtenkennung kennung) {
    return new Nachrichtenkopf(naechste("N"), kennung);
  }

  private String naechste(String praefix) {
    return praefix + ++laufnummer;
  }

  private static String dokumentennummer(Nachricht nachricht) {
    return switch (nachricht) {
      case Utilmd utilmd -> utilmd.dokumentennummer();
      case Mscons mscons -> mscons.dokumentennummer();
      case Aperak aperak -> aperak.dokumentennummer();
      case Contrl contrl -> contrl.kopf().referenz();
    };
  }
}
