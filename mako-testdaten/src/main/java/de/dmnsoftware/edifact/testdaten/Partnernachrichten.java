package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Datenelement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class Partnernachrichten {

  public enum Anlass {
    EINZUG("E01"),
    WECHSEL("E03");

    private final String code;

    Anlass(String code) {
      this.code = code;
    }

    public String code() {
      return code;
    }
  }

  public record Vorgangskopf(
      MarktpartnerId absender, MarktpartnerId empfaenger, String vorgangsnummer) {

    public Vorgangskopf {
      if (vorgangsnummer.isEmpty() || vorgangsnummer.length() > 35) {
        throw new IllegalArgumentException("Vorgangsnummer ist nicht an..35");
      }
    }
  }

  public sealed interface Ablehnung {

    record Einfach(String code) implements Ablehnung {

      private static final Set<String> MIT_FOLGEANGABEN = Set.of("A05", "A06", "A50", "A99");

      public Einfach {
        if (!code.matches("A[0-9]{2}") || MIT_FOLGEANGABEN.contains(code)) {
          throw new IllegalArgumentException("Kein Ablehnungscode ohne Folgeangaben");
        }
      }
    }

    record AndereAnmeldung(Instant lieferbeginn, Instant naechsteBearbeitung)
        implements Ablehnung {}

    record Produktpaket(int produktpaket, String produktcode) implements Ablehnung {

      public Produktpaket {
        if (produktpaket < 1 || produktcode.isEmpty()) {
          throw new IllegalArgumentException("Produktpaket ab 1 und mit Produktcode");
        }
      }
    }

    record Widerspruch(String codeDesAltlieferanten, MarktpartnerId altlieferant)
        implements Ablehnung {}
  }

  private final Clock uhr;
  private int laufnummer;

  public Partnernachrichten(Instant jetzt) {
    this(Clock.fixed(jetzt, ZoneOffset.UTC));
  }

  public Partnernachrichten(Clock uhr) {
    this.uhr = uhr;
  }

  public record Messung(MeloId melo, MarktpartnerId messstellenbetreiber) {}

  public Rohnachricht anmeldebestaetigung(
      Vorgangskopf kopf, String bezugsvorgang, MaloId malo, Instant beginn, Anlass anlass) {
    return anmeldebestaetigung(kopf, bezugsvorgang, malo, beginn, anlass, Optional.empty());
  }

  public Rohnachricht anmeldebestaetigung(
      Vorgangskopf kopf,
      String bezugsvorgang,
      MaloId malo,
      Instant beginn,
      Anlass anlass,
      Optional<Messung> messung) {
    var bau =
        vorgang("E01", kopf)
            .dtm("92", beginn)
            .segment("STS+7++" + anlass.code() + (messung.isPresent() ? "+ZW7" : "+ZW6"))
            .segment("STS+E01++A51:E_0623")
            .segment("LOC+Z16+" + malo.id());
    messung.ifPresent(gemessen -> bau.segment("LOC+Z17+" + gemessen.melo().id()));
    bau.segment("RFF+Z13:55002").segment("RFF+TN:" + bezugsvorgang).segment("RFF+Z60:1");
    messung.ifPresent(gemessen -> {
      var msb = gemessen.messstellenbetreiber().id();
      bau.segment("SEQ+Z98")
          .segment("CCI+++ZB3")
          .segment("CAV+Z91:" + msb + "::Z39:Z20")
          .segment("SEQ+ZF3")
          .segment("RFF+Z19:" + gemessen.melo().id())
          .segment("CCI+++ZB3")
          .segment("CAV+Z91:" + msb + "::Z39:Z20")
          .segment("CAV+ZF0:" + msb);
    });
    return utilmd(bau);
  }

  public Rohnachricht anmeldeablehnung(
      Vorgangskopf kopf, String bezugsvorgang, Anlass anlass, Ablehnung ablehnung) {
    var bau = vorgang("E01", kopf);
    if (ablehnung instanceof Ablehnung.AndereAnmeldung(var lieferbeginn, var naechsteBearbeitung)) {
      bau.dtm("Z07", lieferbeginn).dtm("Z08", naechsteBearbeitung);
    }
    bau.segment("STS+7++" + anlass.code() + "+ZW4");
    switch (ablehnung) {
      case Ablehnung.Einfach(var code) -> bau.segment("STS+E01++" + code + ":E_0622");
      case Ablehnung.AndereAnmeldung _ -> bau.segment("STS+E01++A06:E_0622");
      case Ablehnung.Produktpaket _ -> bau.segment("STS+E01++A05:E_0622");
      case Ablehnung.Widerspruch(var code, var _) ->
          bau.segment("STS+E01++A50:E_0623").segment("STS+Z35++" + code + ":E_0624");
    }
    bau.segment("RFF+Z13:55003").segment("RFF+TN:" + bezugsvorgang);
    switch (ablehnung) {
      case Ablehnung.Produktpaket(var paket, var produkt) ->
          bau.segment("SEQ+Z79+" + paket)
              .segment("PIA", Datenelement.of("5"), Datenelement.of(produkt, "Z11"));
      case Ablehnung.Widerspruch(var _, var altlieferant) -> bau.nad("VY", altlieferant);
      case Ablehnung.Einfach _, Ablehnung.AndereAnmeldung _ -> {}
    }
    return utilmd(bau);
  }

  public Rohnachricht existierendeZuordnung(
      Vorgangskopf kopf, String bezugsvorgang, MaloId malo, MarktpartnerId altlieferant) {
    var bau =
        vorgang("E01", kopf)
            .segment("STS+7++Z26")
            .segment("LOC+Z16+" + malo.id())
            .segment("RFF+Z13:55036")
            .segment("RFF+TN:" + bezugsvorgang)
            .nad("VY", altlieferant);
    return utilmd(bau);
  }

  public Rohnachricht beendigungsanfrage(
      Vorgangskopf kopf,
      MaloId malo,
      Instant ende,
      LocalDate uebertragungstagAnmeldung,
      Anlass anlass,
      Utilmd.Name kunde,
      MarktpartnerId neuerLieferant) {
    var bau =
        vorgang("E02", kopf)
            .dtm("93", ende)
            .dtm("154", uebertragungstagAnmeldung)
            .segment("STS+7++" + anlass.code() + "+ZW4")
            .segment("LOC+Z16+" + malo.id())
            .segment("RFF+Z13:55010")
            .segment(
                "NAD", Datenelement.of("Z09"), Datenelement.LEER, Datenelement.LEER, name(kunde))
            .nad("VY", neuerLieferant);
    return utilmd(bau);
  }

  public Rohnachricht beendigung(Vorgangskopf kopf, MaloId malo, Instant ende) {
    var bau =
        vorgang("E02", kopf)
            .dtm("93", ende)
            .segment("STS+7++ZC8+ZW4")
            .segment("LOC+Z16+" + malo.id())
            .segment("RFF+Z13:55037");
    return utilmd(bau);
  }

  public Rohnachricht zaehlerstand(
      MarktpartnerId messstellenbetreiber,
      MarktpartnerId lieferant,
      MeloId melo,
      Instant ablesung,
      BigDecimal stand,
      String geraetenummer) {
    if (stand.signum() < 0 || stand.scale() > 3) {
      throw new IllegalArgumentException(
          "Zählerstand muss mindestens 0 sein und darf höchstens drei Nachkommastellen haben");
    }
    var bau =
        new Segmentbau()
            .segment("BGM+7+" + naechste("D") + "+9")
            .dtm("137", jetzt())
            .segment("RFF+Z13:13017")
            .nad("MS", messstellenbetreiber)
            .nad("MR", lieferant)
            .segment("UNS+D")
            .segment("NAD+DP")
            .segment("LOC+172+" + melo.id())
            .segment("RFF", Datenelement.of("MG", geraetenummer))
            .segment("LIN+1")
            .segment("PIA", Datenelement.of("5"), Datenelement.of("1-1:1.8.0", "SRW"))
            .segment("QTY", Datenelement.of("220", stand.toPlainString()))
            .dtm("7", ablesung);
    return new Rohnachricht(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.MSCONS), bau.segmente());
  }

  private Segmentbau vorgang(String kategorie, Vorgangskopf kopf) {
    return new Segmentbau()
        .segment("BGM", Datenelement.of(kategorie), Datenelement.of(kopf.vorgangsnummer()))
        .dtm("137", jetzt())
        .nad("MS", kopf.absender())
        .nad("MR", kopf.empfaenger())
        .segment("IDE", Datenelement.of("24"), Datenelement.of(kopf.vorgangsnummer()));
  }

  private static Datenelement name(Utilmd.Name kunde) {
    var teile = new ArrayList<>(kunde.teile());
    while (teile.size() < 5) {
      teile.add("");
    }
    teile.add(kunde.struktur());
    return new Datenelement(List.copyOf(teile));
  }

  private Rohnachricht utilmd(Segmentbau bau) {
    return new Rohnachricht(
        new Nachrichtenkopf(naechste("N"), Nachrichtenkennung.UTILMD), bau.segmente());
  }

  private Instant jetzt() {
    return uhr.instant().truncatedTo(ChronoUnit.MINUTES);
  }

  private synchronized String naechste(String praefix) {
    return praefix + ++laufnummer;
  }
}
