package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.Datenelement;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

public final class Eingangsnachrichten {

  public static final List<Integer> PRUEFIDENTIFIKATOREN =
      List.of(
          55002, 55003, 55005, 55006, 55007, 55010, 55016, 55017, 55018, 55036, 55037, 55038, 55078,
          55080, 13017, 13018, 13019, 13025);

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");
  private static final Duration VIERTELSTUNDE = Duration.ofMinutes(15);

  private final Testkennungen kennungen;
  private final Instant jetzt;
  private int laufnummer;

  public Eingangsnachrichten(Testkennungen kennungen, Instant jetzt) {
    this.kennungen = kennungen;
    this.jetzt = jetzt.truncatedTo(ChronoUnit.MINUTES);
  }

  public Rohnachricht gueltig(
      int pruefidentifikator, MarktpartnerId absender, MarktpartnerId empfaenger) {
    return switch (pruefidentifikator) {
      case 55002 -> anmeldebestaetigung(absender, empfaenger);
      case 55003 -> anmeldeablehnung(absender, empfaenger);
      case 55005 -> abmeldebestaetigung(absender, empfaenger);
      case 55006 -> abmeldeablehnung(absender, empfaenger);
      case 55007 -> beendigungDurchNetzbetreiber(absender, empfaenger);
      case 55010 -> beendigungsanfrage(absender, empfaenger);
      case 55016 -> kuendigung(absender, empfaenger);
      case 55017 -> kuendigungsbestaetigung(absender, empfaenger);
      case 55018 -> kuendigungsablehnung(absender, empfaenger);
      case 55036 -> existierendeZuordnung(absender, empfaenger);
      case 55037 -> beendigungDerZuordnung(absender, empfaenger);
      case 55038 -> aufhebungZukuenftigerZuordnung(absender, empfaenger);
      case 55078 -> anmeldebestaetigungErzeugung(absender, empfaenger);
      case 55080 -> anmeldeablehnungErzeugung(absender, empfaenger);
      case 13017 -> zaehlerstand(absender, empfaenger);
      case 13018 -> lastgangMesslokation(absender, empfaenger);
      case 13019 -> energiemenge(absender, empfaenger);
      case 13025 -> lastgangMarktlokation(absender, empfaenger);
      default ->
          throw new IllegalArgumentException(
              "Kein Generator für Prüfidentifikator " + pruefidentifikator);
    };
  }

  private Rohnachricht anmeldebestaetigung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var malo = kennungen.malo();
    var gemessen = kennungen.eines(List.of(true, false));
    var mitNetzlokation = kennungen.eines(List.of(true, false));
    var nelo = kennungen.nelo().id();
    var melo = kennungen.melo().id();
    var bau =
        vorgang("E01", absender, empfaenger)
            .dtm("92", tagesbeginn(14))
            .segment(
                "STS+7++" + kennungen.eines(List.of("E01", "E03")) + (gemessen ? "+ZW7" : "+ZW6"))
            .segment(
                "STS+E01++" + kennungen.eines(List.of("A51", "A55", "A56", "A58")) + ":E_0623");
    if (mitNetzlokation) {
      bau.segment("LOC+Z18+" + nelo);
    }
    bau.segment("LOC+Z16+" + malo.id());
    if (gemessen) {
      bau.segment("LOC+Z17+" + melo);
    }
    bau.segment("RFF+Z13:55002")
        .segment("RFF+TN:" + naechste("A"))
        .segment("RFF+Z60:" + kennungen.zahl(1, 9));
    var msb = kennungen.codenummer();
    if (mitNetzlokation) {
      bau.segment("SEQ+ZD7").segment("RFF+Z32:" + nelo);
      messstellenbetreiber(bau, msb, "Z39");
    }
    if (gemessen) {
      bau.segment("SEQ+Z98");
      messstellenbetreiber(bau, msb, "Z39:Z20");
      messlokationsdaten(bau, melo, msb);
    }
    return utilmd(bau);
  }

  private Rohnachricht anmeldeablehnung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var antwort = kennungen.eines(List.of("A02:E_0622", "A06:E_0622", "A99:E_0623"));
    var bau = vorgang("E01", absender, empfaenger);
    if (antwort.startsWith("A06")) {
      bau.dtm("Z07", tagesbeginn(21)).dtm("Z08", jetzt.plus(Duration.ofDays(3)));
    }
    bau.segment("STS+7++" + kennungen.eines(List.of("E01", "E03")) + "+ZW4")
        .segment("STS+E01++" + antwort);
    if (antwort.startsWith("A99")) {
      bau.segment("FTX+ACB+++Bitte Vertragskonto pruefen");
    }
    bau.segment("RFF+Z13:55003").segment("RFF+TN:" + naechste("A"));
    return utilmd(bau);
  }

  private Rohnachricht abmeldebestaetigung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var grund = kennungen.eines(List.of("E01", "ZG9"));
    var bau = vorgang("E02", absender, empfaenger);
    if (grund.equals("ZG9")) {
      bau.dtm("92", tagesbeginn(10));
    } else {
      bau.dtm("93", tagesbeginn(10));
    }
    bau.segment("STS+7++" + grund)
        .segment("STS+E01++" + kennungen.eines(List.of("A11", "A27")) + ":E_0607")
        .segment("RFF+Z13:55005")
        .segment("RFF+TN:" + naechste("A"));
    return utilmd(bau);
  }

  private Rohnachricht abmeldeablehnung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var antwort = kennungen.eines(List.of("A01", "A02", "A99"));
    var bau =
        vorgang("E02", absender, empfaenger)
            .segment("STS+7++E01")
            .segment("STS+E01++" + antwort + ":E_0607");
    if (antwort.equals("A99")) {
      bau.segment("FTX+ACB+++Abmeldung nicht zuordenbar");
    }
    bau.segment("RFF+Z13:55006").segment("RFF+TN:" + naechste("A"));
    return utilmd(bau);
  }

  private Rohnachricht beendigungDurchNetzbetreiber(
      MarktpartnerId absender, MarktpartnerId empfaenger) {
    var fiktion = kennungen.eines(List.of(true, false));
    var bau =
        vorgang(fiktion ? "Z90" : "E02", absender, empfaenger)
            .dtm("93", tagesbeginn(7))
            .segment("STS+7++ZT0+ZW4")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("RFF+Z13:55007");
    if (fiktion) {
      bau.segment("RFF+TN:" + naechste("A"));
    }
    return utilmd(bau);
  }

  private Rohnachricht beendigungsanfrage(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E02", absender, empfaenger)
            .dtm("93", tagesbeginn(10))
            .dtm("154", LocalDate.ofInstant(jetzt, DEUTSCHE_ZEIT))
            .segment("STS+7++" + kennungen.eines(List.of("E01", "E03")) + "+ZW4")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("RFF+Z13:55010")
            .segment("NAD+Z09+++" + kennungen.eines(List.of("Muster", "Beispiel")) + ":::::Z01")
            .nad("VY", kennungen.codenummer());
    return utilmd(bau);
  }

  private Rohnachricht kuendigung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau = vorgang("E35", absender, empfaenger);
    if (kennungen.eines(List.of(true, false))) {
      bau.dtm("93", tagesbeginn(30));
    } else {
      bau.dtm("471", tagesbeginn(30));
    }
    bau.segment("STS+7++E03+" + kennungen.eines(List.of("ZW3", "ZW4")));
    if (kennungen.eines(List.of(true, false))) {
      bau.segment("FTX+ACB+++Kuendigung zum Umzug");
    }
    bau.segment("LOC+Z16+" + kennungen.malo().id()).segment("RFF+Z13:55016");
    return utilmd(bau);
  }

  private Rohnachricht kuendigungsbestaetigung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var verbrauchend = kennungen.eines(List.of(true, false));
    var bau =
        vorgang("E35", absender, empfaenger)
            .dtm("93", tagesbeginn(30))
            .segment("STS+7++E03+" + (verbrauchend ? "ZW4" : "ZW3"))
            .segment("STS+E01++" + kennungen.eines(List.of("A03", "A09", "A12", "A17")) + ":E_0614")
            .segment("RFF+Z13:55017")
            .segment("RFF+TN:" + naechste("A"));
    if (verbrauchend) {
      bau.segment("SEQ+Z01").segment("QTY+Z09:" + kennungen.zahl(500, 9000) + ":KWH");
    }
    return utilmd(bau);
  }

  private Rohnachricht kuendigungsablehnung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E35", absender, empfaenger)
            .segment("STS+7++E03")
            .segment("STS+E01++" + kennungen.eines(List.of("A01", "A10", "A18")) + ":E_0614")
            .segment("RFF+Z13:55018")
            .segment("RFF+TN:" + naechste("A"));
    return utilmd(bau);
  }

  private Rohnachricht existierendeZuordnung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E01", absender, empfaenger)
            .segment("STS+7++Z26")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("RFF+Z13:55036")
            .segment("RFF+TN:" + naechste("A"))
            .nad("VY", kennungen.codenummer());
    return utilmd(bau);
  }

  private Rohnachricht beendigungDerZuordnung(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E02", absender, empfaenger)
            .dtm("93", tagesbeginn(7))
            .segment("STS+7++" + kennungen.eines(List.of("ZC8", "ZD9", "ZG6")) + "+ZW4")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("RFF+Z13:55037");
    return utilmd(bau);
  }

  private Rohnachricht aufhebungZukuenftigerZuordnung(
      MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E02", absender, empfaenger)
            .dtm("92", tagesbeginn(14))
            .segment("STS+7++" + kennungen.eines(List.of("ZH0", "ZH1")) + "+ZW4")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("RFF+Z13:55038")
            .nad("VY", kennungen.codenummer());
    return utilmd(bau);
  }

  private Rohnachricht anmeldebestaetigungErzeugung(
      MarktpartnerId absender, MarktpartnerId empfaenger) {
    var melo = kennungen.melo().id();
    var msb = kennungen.codenummer();
    var bau =
        vorgang("E01", absender, empfaenger)
            .dtm("92", tagesbeginn(14))
            .segment("STS+7++E03+ZW0")
            .segment("STS+E01++" + kennungen.eines(List.of("A51", "A55", "A56", "A58")) + ":E_0623")
            .segment("LOC+Z16+" + kennungen.malo().id())
            .segment("LOC+Z17+" + melo)
            .segment("RFF+Z13:55078")
            .segment("RFF+TN:" + naechste("A"))
            .segment("RFF+Z60:" + kennungen.zahl(1, 9))
            .segment("SEQ+Z98");
    messstellenbetreiber(bau, msb, "Z39:Z20");
    messlokationsdaten(bau, melo, msb);
    return utilmd(bau);
  }

  private Rohnachricht anmeldeablehnungErzeugung(
      MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        vorgang("E01", absender, empfaenger)
            .segment("STS+7++E03+ZW3")
            .segment("STS+E01++" + kennungen.eines(List.of("A02", "A07", "A09")) + ":E_0622")
            .segment("RFF+Z13:55080")
            .segment("RFF+TN:" + naechste("A"));
    return utilmd(bau);
  }

  private Rohnachricht zaehlerstand(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var bau =
        messkopf("7", 13017, absender, empfaenger)
            .segment("LOC+172+" + kennungen.melo().id())
            .segment("RFF+MG:" + naechste("Z"))
            .segment("LIN+1")
            .segment("PIA", Datenelement.of("5"), Datenelement.of("1-1:1.8.0", "SRW"))
            .segment("QTY", Datenelement.of("220", menge()))
            .dtm("7", tagesbeginn(-1));
    return mscons(bau);
  }

  private Rohnachricht lastgangMesslokation(MarktpartnerId absender, MarktpartnerId empfaenger) {
    return mscons(lastgang(messkopf("7", 13018, absender, empfaenger), kennungen.melo().id()));
  }

  private Rohnachricht lastgangMarktlokation(MarktpartnerId absender, MarktpartnerId empfaenger) {
    return mscons(lastgang(messkopf("Z48", 13025, absender, empfaenger), kennungen.malo().id()));
  }

  private Rohnachricht energiemenge(MarktpartnerId absender, MarktpartnerId empfaenger) {
    var tage = kennungen.zahl(1, 31);
    var bau =
        messkopf("7", 13019, absender, empfaenger)
            .segment("LOC+172+" + kennungen.malo().id())
            .segment("LIN+1")
            .segment("PIA", Datenelement.of("5"), Datenelement.of("1-1:1.9.0", "SRW"))
            .segment("QTY", Datenelement.of("220", menge()))
            .dtm("163", tagesbeginn(-tage))
            .dtm("164", tagesbeginn(0));
    return mscons(bau);
  }

  private Segmentbau lastgang(Segmentbau bau, String meldepunkt) {
    int viertelstunden = kennungen.zahl(4, 96);
    var beginn = tagesbeginn(-2);
    bau.segment("LOC+172+" + meldepunkt)
        .dtm("163", beginn)
        .dtm("164", beginn.plus(VIERTELSTUNDE.multipliedBy(viertelstunden)))
        .segment("LIN+1")
        .segment("PIA", Datenelement.of("5"), Datenelement.of("1-1:1.29.0", "SRW"));
    for (int i = 0; i < viertelstunden; i++) {
      var von = beginn.plus(VIERTELSTUNDE.multipliedBy(i));
      bau.segment("QTY", Datenelement.of("220", menge()))
          .dtm("163", von)
          .dtm("164", von.plus(VIERTELSTUNDE));
    }
    return bau;
  }

  private Segmentbau vorgang(String kategorie, MarktpartnerId absender, MarktpartnerId empfaenger) {
    return new Segmentbau()
        .segment("BGM+" + kategorie + "+" + naechste("D"))
        .dtm("137", jetzt)
        .nad("MS", absender)
        .nad("MR", empfaenger)
        .segment("IDE+24+" + naechste("V"));
  }

  private Segmentbau messkopf(
      String dokumentenname,
      int pruefidentifikator,
      MarktpartnerId absender,
      MarktpartnerId empfaenger) {
    return new Segmentbau()
        .segment("BGM+" + dokumentenname + "+" + naechste("D") + "+9")
        .dtm("137", jetzt)
        .segment("RFF+Z13:" + pruefidentifikator)
        .nad("MS", absender)
        .nad("MR", empfaenger)
        .segment("UNS+D")
        .segment("NAD+DP");
  }

  private static void messstellenbetreiber(
      Segmentbau bau, MarktpartnerId msb, String merkmalswerte) {
    bau.segment("CCI+++ZB3").segment("CAV+Z91:" + msb.id() + "::" + merkmalswerte);
  }

  private static void messlokationsdaten(Segmentbau bau, String melo, MarktpartnerId msb) {
    bau.segment("SEQ+ZF3").segment("RFF+Z19:" + melo);
    messstellenbetreiber(bau, msb, "Z39:Z20");
    bau.segment("CAV+ZF0:" + msb.id());
  }

  private String menge() {
    return BigDecimal.valueOf(kennungen.zahl(0, 9_999_999), kennungen.zahl(0, 3)).toPlainString();
  }

  private Instant tagesbeginn(int tage) {
    return LocalDate.ofInstant(jetzt, DEUTSCHE_ZEIT)
        .plusDays(tage)
        .atStartOfDay(DEUTSCHE_ZEIT)
        .toInstant();
  }

  private Rohnachricht utilmd(Segmentbau bau) {
    return new Rohnachricht(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.UTILMD), bau.segmente());
  }

  private Rohnachricht mscons(Segmentbau bau) {
    return new Rohnachricht(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.MSCONS), bau.segmente());
  }

  private String naechste(String praefix) {
    return praefix + ++laufnummer;
  }
}
