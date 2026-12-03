package de.dmnsoftware.simulator.schale;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Ablehnung;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Messung;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Vorgangskopf;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.simulator.messstellenbetreiber.Zaehlerstandmeldung;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund;
import de.dmnsoftware.simulator.netzbetreiber.Antwort;
import de.dmnsoftware.simulator.postfach.Postfach.Datei;
import de.dmnsoftware.simulator.verhalten.Kaputtart;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class Antwortbau {

  private static final Logger log = LoggerFactory.getLogger(Antwortbau.class);

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");
  private static final DateTimeFormatter TAG =
      DateTimeFormatter.ofPattern("uuuuMMdd").withZone(ZoneOffset.UTC);
  private static final Pattern UNT = Pattern.compile("UNT\\+([0-9]+)\\+");
  private static final String FREMDE_REFERENZ = "UNBEKANNT00000000";
  private static final Utilmd.Name OHNE_NAMEN = new Utilmd.Name(List.of("Kunde"), "Z01");

  private final Clock uhr;
  private final Partnernachrichten partner;
  private final AtomicLong referenzen;

  Antwortbau(Clock uhr) {
    this.uhr = uhr;
    this.partner = new Partnernachrichten(uhr);
    this.referenzen = new AtomicLong(uhr.instant().getEpochSecond());
  }

  Optional<Datei> datei(
      String netzbetreiber,
      Antwort antwort,
      Function<String, Optional<Anmeldekontext>> kontexte,
      Function<String, Optional<Messung>> messungen) {
    var nb = partner(netzbetreiber);
    var empfaenger = partner(antwort.empfaenger());
    return switch (antwort) {
      case Antwort.Anerkennung(var anmeldung) ->
          kontexte
              .apply(anmeldung.vorgangsnummer())
              .map(kontext -> aperak(nb, empfaenger, kontext, Optional.empty()));
      case Antwort.Abweisung(var anmeldung, var code) ->
          kontexte
              .apply(anmeldung.vorgangsnummer())
              .map(kontext -> aperak(nb, empfaenger, kontext, Optional.of(code)));
      case Antwort.Beschaedigt(var endantwort, var art) ->
          endantwort(nb, empfaenger, endantwort, kontexte, messungen)
              .map(roh -> beschaedigt(roh, art))
              .map(roh -> datei(nb, empfaenger, roh, art == Kaputtart.SYNTAX));
      case Antwort.Endantwort endantwort ->
          endantwort(nb, empfaenger, endantwort, kontexte, messungen)
              .map(roh -> datei(nb, empfaenger, roh, false));
      case Antwort.ExistierendeZuordnung(var anmeldung, var altlieferant) ->
          Optional.of(
              datei(
                  nb,
                  empfaenger,
                  partner.existierendeZuordnung(
                      kopf(nb, empfaenger),
                      anmeldung.vorgangsnummer(),
                      new MaloId(anmeldung.malo()),
                      partner(altlieferant)),
                  false));
      case Antwort.Beendigungsanfrage anfrage ->
          kontexte
              .apply(anfrage.anmeldung().vorgangsnummer())
              .or(() -> Optional.of(fremderKontext(anfrage.anmeldung().vorgangsnummer())))
              .map(kontext ->
                  datei(
                      nb,
                      empfaenger,
                      partner.beendigungsanfrage(
                          new Vorgangskopf(nb, empfaenger, anfrage.vorgangsnummer()),
                          new MaloId(anfrage.anmeldung().malo()),
                          tagesbeginn(anfrage.anmeldung().zuordnungsbeginn()),
                          anfrage.uebertragungstagAnmeldung(),
                          kontext.anlass(),
                          kontext.kunde().orElse(OHNE_NAMEN),
                          partner(anfrage.anmeldung().lieferant())),
                      false));
      case Antwort.Beendigung beendigung ->
          Optional.of(
              datei(
                  nb,
                  empfaenger,
                  partner.beendigung(
                      new Vorgangskopf(nb, empfaenger, beendigung.vorgangsnummer()),
                      new MaloId(beendigung.malo()),
                      tagesbeginn(beendigung.zuordnungsende())),
                  false));
    };
  }

  Datei zaehlerstand(String messstellenbetreiber, Zaehlerstandmeldung meldung) {
    var msb = partner(messstellenbetreiber);
    var lieferant = partner(meldung.lieferant());
    return datei(
        msb,
        lieferant,
        partner.zaehlerstand(
            msb,
            lieferant,
            new MeloId(meldung.melo()),
            meldung.ablesung(),
            meldung.stand(),
            "G" + meldung.malo()),
        false);
  }

  Datei aperak(MarktpartnerId absender, MarktpartnerId empfaenger, Anmeldekontext kontext) {
    return aperak(absender, empfaenger, kontext, Optional.empty());
  }

  private Datei aperak(
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Anmeldekontext kontext,
      Optional<String> fehlercode) {
    var jetzt = jetzt();
    var aperak =
        new Aperak(
            new Nachrichtenkopf("A" + referenzen.incrementAndGet(), Nachrichtenkennung.APERAK),
            fehlercode.isPresent() ? "313" : "312",
            "AP" + referenzen.incrementAndGet(),
            jetzt,
            kontext.datenaustauschreferenz(),
            kontext.erstellt(),
            fehlercode.isPresent() ? Optional.empty() : Optional.of(kontext.dokumentennummer()),
            fehlercode.isPresent() ? Optional.empty() : Optional.of(kontext.vorgangsnummer()),
            absender,
            empfaenger,
            fehlercode
                .map(code ->
                    List.of(
                        new Aperak.Anwendungsfehler(
                            code,
                            kontext.nachrichtenreferenz(),
                            kontext.dokumentennummer(),
                            Optional.of(kontext.vorgangsnummer()),
                            List.of())))
                .orElse(List.of()));
    var roh =
        new Rohnachricht(
            aperak.kopf(), new Nachrichtenschreiber(Trennzeichen.STANDARD).schreiben(aperak));
    return datei(absender, empfaenger, roh, false);
  }

  private Optional<Rohnachricht> endantwort(
      MarktpartnerId nb,
      MarktpartnerId empfaenger,
      Antwort.Endantwort endantwort,
      Function<String, Optional<Anmeldekontext>> kontexte,
      Function<String, Optional<Messung>> messungen) {
    var anmeldung = endantwort.anmeldung();
    var kontext = kontexte.apply(anmeldung.vorgangsnummer());
    if (kontext.isEmpty()) {
      return Optional.empty();
    }
    var kopf = kopf(nb, empfaenger);
    return Optional.of(
        switch (endantwort) {
          case Antwort.Bestaetigung(var _, var beginn) ->
              partner.anmeldebestaetigung(
                  kopf,
                  anmeldung.vorgangsnummer(),
                  new MaloId(anmeldung.malo()),
                  tagesbeginn(beginn),
                  kontext.get().anlass(),
                  messungen.apply(anmeldung.malo()));
          case Antwort.Ablehnung(var _, var grund) ->
              partner.anmeldeablehnung(
                  kopf,
                  anmeldung.vorgangsnummer(),
                  kontext.get().anlass(),
                  ablehnung(grund, kontext.get()));
        });
  }

  private Ablehnung ablehnung(Ablehnungsgrund grund, Anmeldekontext kontext) {
    return switch (grund) {
      case Ablehnungsgrund.Vorlauffrist vorlauf -> new Ablehnung.Einfach(vorlauf.code());
      case Ablehnungsgrund.KeineMarktkommunikation keine -> new Ablehnung.Einfach(keine.code());
      case Ablehnungsgrund.AnforderungenNichtErfuellbar _ ->
          new Ablehnung.Produktpaket(
              1,
              kontext
                  .produktcode()
                  .orElseThrow(() ->
                      new IllegalStateException("A05 braucht ein Produkt aus der Anmeldung")));
      case Ablehnungsgrund.AndereAnmeldungInBearbeitung(var lieferbeginn, var naechste) ->
          new Ablehnung.AndereAnmeldung(
              tagesbeginn(lieferbeginn), naechste.orElseGet(this::naechsteBearbeitungOhneKalender));
      case Ablehnungsgrund.WiderspruchAltlieferant(var altlieferant, var code) ->
          new Ablehnung.Widerspruch(code, partner(altlieferant));
    };
  }

  private Instant naechsteBearbeitungOhneKalender() {
    log.warn("Kalenderjahr fehlt, DTM+Z08 ist der nächste Kalendertag 11:00, bitte klären");
    return LocalDate.ofInstant(jetzt(), DEUTSCHE_ZEIT)
        .plusDays(1)
        .atTime(LocalTime.of(11, 0))
        .atZone(DEUTSCHE_ZEIT)
        .toInstant();
  }

  private Rohnachricht beschaedigt(Rohnachricht roh, Kaputtart art) {
    return switch (art) {
      case SYNTAX -> roh;
      case AHB ->
          new Rohnachricht(
              roh.kopf(),
              roh.segmente().stream()
                  .filter(
                      segment -> !(segment.tag().equals("DTM") && segment.qualifier().equals("92")))
                  .toList());
      case FREMDE_REFERENZ ->
          new Rohnachricht(
              roh.kopf(),
              roh.segmente().stream()
                  .map(segment ->
                      segment.tag().equals("RFF") && segment.qualifier().equals("TN")
                          ? new Segment("RFF", Datenelement.of("TN", FREMDE_REFERENZ))
                          : segment)
                  .toList());
    };
  }

  private Datei datei(
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Rohnachricht roh,
      boolean falscherZaehler) {
    var erstellt = jetzt();
    var referenz = Long.toString(referenzen.incrementAndGet());
    var kopf =
        new Interchangekopf(
            absender, empfaenger, erstellt, referenz, anwendungsreferenz(roh), false);
    var ausgabe = new ByteArrayOutputStream();
    try {
      var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, kopf);
      schreiber.nachricht(roh.kopf(), roh.segmente());
      schreiber.abschliessen();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var inhalt = ausgabe.toByteArray();
    if (falscherZaehler) {
      inhalt = mitFalschemZaehler(inhalt);
    }
    var typ = roh.kopf().kennung().typ();
    var name =
        String.join("_", typ, "", absender.id(), empfaenger.id(), TAG.format(erstellt), referenz)
            + ".txt";
    return new Datei(name, inhalt);
  }

  private static Optional<String> anwendungsreferenz(Rohnachricht roh) {
    if (!roh.kopf().kennung().typ().equals("MSCONS")) {
      return Optional.empty();
    }
    return roh.segmente().stream()
        .filter(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"))
        .findFirst()
        .map(segment ->
            switch (segment.komponente(0, 1)) {
              case "13017" -> "VL";
              case "13018", "13025" -> "TL";
              default -> "EM";
            });
  }

  private static byte[] mitFalschemZaehler(byte[] inhalt) {
    var text = new String(inhalt, ISO_8859_1);
    var treffer = UNT.matcher(text);
    if (!treffer.find()) {
      return inhalt;
    }
    var falsch = Integer.parseInt(treffer.group(1)) + 1;
    return (text.substring(0, treffer.start(1)) + falsch + text.substring(treffer.end(1)))
        .getBytes(ISO_8859_1);
  }

  private Vorgangskopf kopf(MarktpartnerId absender, MarktpartnerId empfaenger) {
    return new Vorgangskopf(absender, empfaenger, "NB" + referenzen.incrementAndGet());
  }

  private Anmeldekontext fremderKontext(String vorgangsnummer) {
    return new Anmeldekontext(
        "",
        jetzt(),
        "",
        "",
        vorgangsnummer,
        Partnernachrichten.Anlass.WECHSEL,
        Optional.empty(),
        Optional.empty());
  }

  private Instant jetzt() {
    return uhr.instant().truncatedTo(ChronoUnit.MINUTES);
  }

  private static Instant tagesbeginn(LocalDate tag) {
    return tag.atStartOfDay(DEUTSCHE_ZEIT).toInstant();
  }

  static MarktpartnerId partner(String id) {
    var vergabestelle =
        id.startsWith("99")
            ? Vergabestelle.BDEW
            : id.startsWith("98") ? Vergabestelle.DVGW : Vergabestelle.GS1;
    return new MarktpartnerId(id, vergabestelle);
  }
}
